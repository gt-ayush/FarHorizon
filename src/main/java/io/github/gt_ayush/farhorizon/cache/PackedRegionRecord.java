package io.github.gt_ayush.farhorizon.cache;

import io.github.gt_ayush.farhorizon.protocol.CacheSchema;
import java.util.Arrays;
import java.util.Objects;

public final class PackedRegionRecord {
    private final int schemaVersion;
    private final RegionCacheKey key;
    private final byte[] packedPayload;

    public PackedRegionRecord(int schemaVersion, RegionCacheKey key, byte[] packedPayload) {
        if (CacheSchema.classifyVersion(schemaVersion) != CacheSchema.VersionStatus.CURRENT) {
            throw new IllegalArgumentException("Unsupported cache schema version: " + schemaVersion);
        }
        this.schemaVersion = schemaVersion;
        this.key = Objects.requireNonNull(key, "key");
        Objects.requireNonNull(packedPayload, "packedPayload");
        if (packedPayload.length == 0) {
            throw new IllegalArgumentException("Packed region payload must not be empty");
        }
        this.packedPayload = packedPayload.clone();
    }

    public int schemaVersion() {
        return schemaVersion;
    }

    public RegionCacheKey key() {
        return key;
    }

    public byte[] packedPayload() {
        return packedPayload.clone();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof PackedRegionRecord that)) {
            return false;
        }
        return schemaVersion == that.schemaVersion
                && key.equals(that.key)
                && Arrays.equals(packedPayload, that.packedPayload);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(schemaVersion, key);
        return 31 * result + Arrays.hashCode(packedPayload);
    }
}
