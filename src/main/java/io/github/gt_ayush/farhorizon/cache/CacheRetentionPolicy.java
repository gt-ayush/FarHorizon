package io.github.gt_ayush.farhorizon.cache;

public record CacheRetentionPolicy(long maxDiskBytes, int expirationDays) {
    public static final long UNLIMITED = -1;

    public CacheRetentionPolicy {
        if (maxDiskBytes < UNLIMITED) {
            throw new IllegalArgumentException("maxDiskBytes must be -1 or a non-negative byte count");
        }
        if (expirationDays < UNLIMITED) {
            throw new IllegalArgumentException("expirationDays must be -1 or a non-negative day count");
        }
    }

    public static CacheRetentionPolicy unlimited() {
        return new CacheRetentionPolicy(UNLIMITED, -1);
    }

    public boolean hasDiskLimit() {
        return maxDiskBytes != UNLIMITED;
    }

    public boolean hasExpiration() {
        return expirationDays != UNLIMITED;
    }
}
