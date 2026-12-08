package io.github.gt_ayush.farhorizon.cache;

import io.github.gt_ayush.farhorizon.protocol.CacheSchema;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

public final class RegionFileCache {
    static final int FILE_MAGIC = 0x46485200;
    static final int FINGERPRINT_BYTES = 32;
    static final int CHECKSUM_BYTES = 32;
    public static final int MAX_PACKED_PAYLOAD_BYTES = 16 * 1024 * 1024;

    private static final String FILE_EXTENSION = ".fhr";

    private final Path directory;

    public RegionFileCache(Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory")
                .toAbsolutePath()
                .normalize();
    }

    public Optional<PackedRegionRecord> lookup(RegionCacheKey key) throws IOException {
        Objects.requireNonNull(key, "key");
        Path path = recordPath(key);
        try (DataInputStream input = new DataInputStream(Files.newInputStream(path))) {
            return Optional.of(readRecord(input, key));
        } catch (NoSuchFileException exception) {
            return Optional.empty();
        } catch (MalformedRegionRecordException exception) {
            throw new CorruptRegionException(key, path, exception);
        }
    }

    public ReadThroughResult getOrGenerate(
            RegionCacheKey key,
            Supplier<PackedRegionRecord> generator) throws IOException {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(generator, "generator");

        Optional<PackedRegionRecord> cached = lookup(key);
        if (cached.isPresent()) {
            return new ReadThroughResult(cached.get(), true);
        }

        PackedRegionRecord generated = Objects.requireNonNull(
                generator.get(), "generator returned null");
        if (!key.equals(generated.key())) {
            throw new IllegalArgumentException("Generated region record does not match the requested cache key");
        }
        write(generated);
        return new ReadThroughResult(generated, false);
    }

    public void write(PackedRegionRecord record) throws IOException {
        Objects.requireNonNull(record, "record");
        byte[] payload = record.packedPayload();
        if (payload.length > MAX_PACKED_PAYLOAD_BYTES) {
            throw new IOException(
                    "Packed region payload exceeds the limit of " + MAX_PACKED_PAYLOAD_BYTES + " bytes");
        }

        byte[] keyFingerprint = HexFormat.of().parseHex(record.key().fingerprint());
        byte[] checksum = checksum(record.schemaVersion(), keyFingerprint, payload);
        Path target = recordPath(record.key());
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, target.getFileName() + ".", ".tmp");
        try {
            try (DataOutputStream output = new DataOutputStream(
                    Files.newOutputStream(temporary, StandardOpenOption.WRITE))) {
                output.writeInt(FILE_MAGIC);
                output.writeInt(record.schemaVersion());
                output.write(keyFingerprint);
                output.writeInt(payload.length);
                output.write(payload);
                output.write(checksum);
            }
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException exception) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupException) {
                exception.addSuppressed(cleanupException);
            }
            throw exception;
        }
    }

    private PackedRegionRecord readRecord(DataInputStream input, RegionCacheKey expectedKey)
            throws IOException {
        try {
            int magic = input.readInt();
            int schemaVersion = input.readInt();
            CacheSchema.VersionStatus schemaStatus = CacheSchema.classifyVersion(schemaVersion);
            if (schemaStatus != CacheSchema.VersionStatus.CURRENT) {
                throw new UnsupportedSchemaException(schemaVersion, schemaStatus);
            }
            if (magic != FILE_MAGIC) {
                throw new MalformedRegionRecordException("Invalid region record marker");
            }

            byte[] storedFingerprint = new byte[FINGERPRINT_BYTES];
            input.readFully(storedFingerprint);
            byte[] expectedFingerprint = HexFormat.of().parseHex(expectedKey.fingerprint());
            if (!MessageDigest.isEqual(storedFingerprint, expectedFingerprint)) {
                throw new MalformedRegionRecordException("Region record identity does not match its cache key");
            }

            int payloadLength = input.readInt();
            if (payloadLength <= 0 || payloadLength > MAX_PACKED_PAYLOAD_BYTES) {
                throw new MalformedRegionRecordException("Invalid packed region payload length: " + payloadLength);
            }

            byte[] payload = new byte[payloadLength];
            input.readFully(payload);
            byte[] storedChecksum = new byte[CHECKSUM_BYTES];
            input.readFully(storedChecksum);
            if (input.read() != -1) {
                throw new MalformedRegionRecordException("Region record contains trailing bytes");
            }

            byte[] expectedChecksum = checksum(schemaVersion, storedFingerprint, payload);
            if (!MessageDigest.isEqual(storedChecksum, expectedChecksum)) {
                throw new MalformedRegionRecordException("Region record checksum does not match");
            }
            return new PackedRegionRecord(schemaVersion, expectedKey, payload);
        } catch (EOFException exception) {
            throw new MalformedRegionRecordException("Region record is incomplete", exception);
        }
    }

    Path recordPath(RegionCacheKey key) {
        return directory.resolve(key.fingerprint() + FILE_EXTENSION);
    }

    private static byte[] checksum(int schemaVersion, byte[] keyFingerprint, byte[] payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateInt(digest, FILE_MAGIC);
            updateInt(digest, schemaVersion);
            digest.update(keyFingerprint);
            updateInt(digest, payload.length);
            digest.update(payload);
            return digest.digest();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("The Java runtime does not provide SHA-256", exception);
        }
    }

    private static void updateInt(MessageDigest digest, int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }

    public static final class CorruptRegionException extends IOException {
        private final RegionCacheKey key;
        private final Path path;

        private CorruptRegionException(RegionCacheKey key, Path path, IOException cause) {
            super("Corrupt region cache entry", cause);
            this.key = key;
            this.path = path;
        }

        public RegionCacheKey key() {
            return key;
        }

        public Path path() {
            return path;
        }
    }

    public static final class UnsupportedSchemaException extends IOException {
        private final int schemaVersion;
        private final CacheSchema.VersionStatus status;

        private UnsupportedSchemaException(int schemaVersion, CacheSchema.VersionStatus status) {
            super("Cache schema version " + schemaVersion + " is not supported (" + status + ")");
            this.schemaVersion = schemaVersion;
            this.status = status;
        }

        public int schemaVersion() {
            return schemaVersion;
        }

        public CacheSchema.VersionStatus status() {
            return status;
        }
    }

    public record ReadThroughResult(PackedRegionRecord record, boolean cacheHit) {
        public ReadThroughResult {
            Objects.requireNonNull(record, "record");
        }
    }

    private static final class MalformedRegionRecordException extends IOException {
        private MalformedRegionRecordException(String message) {
            super(message);
        }

        private MalformedRegionRecordException(String message, IOException cause) {
            super(message, cause);
        }
    }
}
