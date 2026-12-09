package io.github.gt_ayush.farhorizon.cache;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.gt_ayush.farhorizon.coordinate.RegionCoordinate;
import io.github.gt_ayush.farhorizon.protocol.CacheSchema;
import io.github.gt_ayush.farhorizon.protocol.GenerationInputs;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RegionFileCacheTest {
    private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld");
    private static final GenerationInputs INPUTS =
            new GenerationInputs(OVERWORLD, fingerprint('a'), fingerprint('b'), fingerprint('c'));

    @TempDir
    Path temporaryDirectory;

    @Test
    void lookupMissesThenReusesARecordAcrossStoreInstances() throws IOException {
        Path cacheDirectory = temporaryDirectory.resolve("cache");
        RegionFileCache firstStore = new RegionFileCache(cacheDirectory);
        RegionCacheKey key = key(0);
        PackedRegionRecord record = record(key, (byte) 1);

        assertEquals(Optional.empty(), firstStore.lookup(key));
        firstStore.write(record);

        assertEquals(Optional.of(record), new RegionFileCache(cacheDirectory).lookup(key));
    }

    @Test
    void getOrGenerateUsesCacheBeforeCallingGeneratorAndStoresMisses() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey cachedKey = key(0);
        PackedRegionRecord cachedRecord = record(cachedKey, (byte) 1);
        store.write(cachedRecord);
        AtomicInteger cachedGeneratorCalls = new AtomicInteger();

        RegionFileCache.ReadThroughResult cachedResult = store.getOrGenerate(cachedKey, () -> {
            cachedGeneratorCalls.incrementAndGet();
            return record(cachedKey, (byte) 9);
        });
        assertEquals(cachedRecord, cachedResult.record());
        assertTrue(cachedResult.cacheHit());
        assertEquals(0, cachedGeneratorCalls.get());

        RegionCacheKey missingKey = key(1);
        PackedRegionRecord generatedRecord = record(missingKey, (byte) 2);
        AtomicInteger missGeneratorCalls = new AtomicInteger();
        RegionFileCache.ReadThroughResult generatedResult = store.getOrGenerate(missingKey, () -> {
            missGeneratorCalls.incrementAndGet();
            return generatedRecord;
        });
        assertEquals(generatedRecord, generatedResult.record());
        assertFalse(generatedResult.cacheHit());
        assertEquals(1, missGeneratorCalls.get());
        assertEquals(Optional.of(generatedRecord), store.lookup(missingKey));
    }

    @Test
    void getOrGenerateRejectsARecordForAnotherKey() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey requestedKey = key(0);
        RegionCacheKey otherKey = key(1);

        assertThrows(IllegalArgumentException.class,
                () -> store.getOrGenerate(requestedKey, () -> record(otherKey, (byte) 1)));
        assertEquals(Optional.empty(), store.lookup(requestedKey));
    }

    @Test
    void interruptedTemporaryFileDoesNotHideTheLastCommittedRecord() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey key = key(0);
        PackedRegionRecord previous = record(key, (byte) 1);
        store.write(previous);

        Path interruptedTemporary = store.recordPath(key)
                .resolveSibling(key.fingerprint() + ".interrupted.tmp");
        Files.write(interruptedTemporary, new byte[] {1, 2, 3});

        assertEquals(Optional.of(previous), store.lookup(key));
        store.write(record(key, (byte) 2));
        assertEquals(Optional.of(record(key, (byte) 2)), store.lookup(key));
        assertTrue(Files.exists(interruptedTemporary));
    }

    @Test
    void corruptEntryIsReportedIndividuallyAndCanBeReplaced() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey firstKey = key(0);
        RegionCacheKey secondKey = key(1);
        PackedRegionRecord secondRecord = record(secondKey, (byte) 2);
        store.write(record(firstKey, (byte) 1));
        store.write(secondRecord);

        Path corruptPath = store.recordPath(firstKey);
        byte[] bytes = Files.readAllBytes(corruptPath);
        bytes[bytes.length - 1] ^= 1;
        Files.write(corruptPath, bytes);

        RegionFileCache.CorruptRegionException exception = assertThrows(
                RegionFileCache.CorruptRegionException.class,
                () -> store.lookup(firstKey));
        assertEquals(firstKey, exception.key());
        assertTrue(Files.exists(corruptPath));
        assertEquals(Optional.of(secondRecord), store.lookup(secondKey));

        PackedRegionRecord regenerated = record(firstKey, (byte) 3);
        store.write(regenerated);
        assertEquals(Optional.of(regenerated), store.lookup(firstKey));
    }

    @Test
    void invalidAndUnsupportedSchemasAreRejectedWithoutChangingStoredFiles() throws IOException {
        for (int schemaVersion : List.of(0, CacheSchema.CURRENT_VERSION + 1)) {
            RegionFileCache store = new RegionFileCache(
                    temporaryDirectory.resolve("cache-" + schemaVersion));
            RegionCacheKey key = key(schemaVersion);
            store.write(record(key, (byte) 1));

            Path path = store.recordPath(key);
            byte[] bytes = Files.readAllBytes(path);
            ByteBuffer.wrap(bytes).putInt(Integer.BYTES, schemaVersion);
            Files.write(path, bytes);
            byte[] unsupportedRecord = Files.readAllBytes(path);

            RegionFileCache.UnsupportedSchemaException exception = assertThrows(
                    RegionFileCache.UnsupportedSchemaException.class,
                    () -> store.lookup(key));
            assertEquals(schemaVersion, exception.schemaVersion());
            assertEquals(CacheSchema.classifyVersion(schemaVersion), exception.status());
            assertArrayEquals(unsupportedRecord, Files.readAllBytes(path));
        }
    }

    @Test
    void oversizedPayloadLengthIsRejectedBeforeAllocation() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey key = key(0);
        Path path = store.recordPath(key);
        Files.createDirectories(path.getParent());
        try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(path))) {
            output.writeInt(RegionFileCache.FILE_MAGIC);
            output.writeInt(CacheSchema.CURRENT_VERSION);
            output.write(java.util.HexFormat.of().parseHex(key.fingerprint()));
            output.writeInt(RegionFileCache.MAX_PACKED_PAYLOAD_BYTES + 1);
        }

        assertThrows(RegionFileCache.CorruptRegionException.class, () -> store.lookup(key));
        assertTrue(Files.exists(path));
        assertFalse(Files.exists(store.recordPath(key(1))));
    }

    @Test
    void expirationEvictsOldUnpinnedEntriesOnly() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey oldKey = key(0);
        RegionCacheKey pinnedKey = key(1);
        store.write(record(oldKey, (byte) 1));
        store.write(record(pinnedKey, (byte) 2));
        store.pin(pinnedKey);

        long nowMillis = 2_000_000_000_000L;
        Files.setLastModifiedTime(store.recordPath(oldKey),
                FileTime.fromMillis(nowMillis - 10L * 24L * 60L * 60L * 1000L));
        Files.setLastModifiedTime(store.recordPath(pinnedKey),
                FileTime.fromMillis(nowMillis - 10L * 24L * 60L * 60L * 1000L));

        RegionFileCache.RetentionResult result = store.applyRetention(
                new CacheRetentionPolicy(-1L, 1),
                nowMillis);

        assertFalse(Files.exists(store.recordPath(oldKey)));
        assertTrue(Files.exists(store.recordPath(pinnedKey)));
        assertTrue(store.isPinned(pinnedKey));
        assertEquals(1, result.evictedEntries());
        assertTrue(result.evictedBytes() > 0);
    }

    @Test
    void diskCapUsesLruAndNeverEvictsPinnedEntries() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey oldestKey = key(0);
        RegionCacheKey pinnedKey = key(1);
        store.write(record(oldestKey, (byte) 1));
        store.write(record(pinnedKey, (byte) 2));
        store.pin(pinnedKey);

        long nowMillis = 1_800_000_000_000L;
        Files.setLastModifiedTime(store.recordPath(oldestKey),
                FileTime.fromMillis(nowMillis - 20_000));
        Files.setLastModifiedTime(store.recordPath(pinnedKey),
                FileTime.fromMillis(nowMillis - 10_000));

        RegionFileCache.RetentionResult result = store.applyRetention(
                new CacheRetentionPolicy(0, -1),
                nowMillis);

        assertFalse(Files.exists(store.recordPath(oldestKey)));
        assertTrue(Files.exists(store.recordPath(pinnedKey)));
        assertEquals(1, result.evictedEntries());
    }

    @Test
    void pinMarkerOutlivesADeletedEntryAndCanBeUnpinned() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey key = key(0);
        store.write(record(key, (byte) 1));
        store.pin(key);

        assertTrue(store.isPinned(key));
        Files.deleteIfExists(store.recordPath(key));
        assertTrue(store.isPinned(key));

        store.unpin(key);
        assertFalse(store.isPinned(key));
    }

    @Test
    void lookupUpdatesLastModifiedTimeForLru() throws IOException {
        RegionFileCache store = new RegionFileCache(temporaryDirectory.resolve("cache"));
        RegionCacheKey key = key(0);
        store.write(record(key, (byte) 1));
        Path path = store.recordPath(key);
        long oldMillis = 1_000_000_000_000L;
        Files.setLastModifiedTime(path, FileTime.fromMillis(oldMillis));

        assertTrue(store.lookup(key).isPresent());
        assertTrue(Files.getLastModifiedTime(path).toMillis() > oldMillis);
    }

    private static RegionCacheKey key(int regionX) {
        return new RegionCacheKey(
                INPUTS,
                new RegionCoordinate(OVERWORLD, regionX, 0),
                0,
                fingerprint('e'));
    }

    private static PackedRegionRecord record(RegionCacheKey key, byte value) {
        return new PackedRegionRecord(CacheSchema.CURRENT_VERSION, key, new byte[] {value, 4, 5});
    }

    private static String fingerprint(char character) {
        return String.valueOf(character).repeat(64);
    }
}
