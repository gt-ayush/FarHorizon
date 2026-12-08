package io.github.gt_ayush.farhorizon.cache;

import io.github.gt_ayush.farhorizon.coordinate.RegionCoordinate;
import io.github.gt_ayush.farhorizon.protocol.GenerationInputs;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

public record RegionCacheKey(
        GenerationInputs generationInputs,
        RegionCoordinate region,
        int lodLevel,
        String generationProfileFingerprint) {
    public static final int KEY_FORMAT_VERSION = 2;
    public static final int GENERATION_ALGORITHM_VERSION = 1;

    private static final String HASH_DOMAIN = "farhorizon:region-cache-key";

    public RegionCacheKey {
        Objects.requireNonNull(generationInputs, "generationInputs");
        Objects.requireNonNull(region, "region");
        if (!generationInputs.dimension().equals(region.dimension())) {
            throw new IllegalArgumentException("Generation input and region dimensions must match");
        }
        if (lodLevel < 0) {
            throw new IllegalArgumentException("LoD level must not be negative");
        }
        requireSha256Fingerprint(generationProfileFingerprint, "generationProfileFingerprint");
    }

    public String fingerprint() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, HASH_DOMAIN);
            updateInt(digest, KEY_FORMAT_VERSION);
            updateInt(digest, GENERATION_ALGORITHM_VERSION);
            updateString(digest, generationInputs.dimension().toString());
            updateString(digest, generationInputs.seedFingerprint());
            updateString(digest, generationInputs.registryFingerprint());
            updateString(digest, generationInputs.generatorSettingsFingerprint());
            updateInt(digest, RegionCoordinate.REGION_SIZE_CHUNKS);
            updateInt(digest, region.x());
            updateInt(digest, region.z());
            updateInt(digest, lodLevel);
            updateString(digest, generationProfileFingerprint);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("The Java runtime does not provide SHA-256", exception);
        }
    }

    private static void updateString(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        updateInt(digest, bytes.length);
        digest.update(bytes);
    }

    private static void updateInt(MessageDigest digest, int value) {
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(value).array());
    }

    private static void requireSha256Fingerprint(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName);
        if (value.length() != 64) {
            throw new IllegalArgumentException(fieldName + " must be a lowercase SHA-256 fingerprint");
        }
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f'))) {
                throw new IllegalArgumentException(fieldName + " must be a lowercase SHA-256 fingerprint");
            }
        }
    }
}
