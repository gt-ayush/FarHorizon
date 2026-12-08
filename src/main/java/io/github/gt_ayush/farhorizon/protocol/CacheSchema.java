package io.github.gt_ayush.farhorizon.protocol;

public final class CacheSchema {
    public static final int CURRENT_VERSION = 1;

    private CacheSchema() {
    }

    public static VersionStatus classifyVersion(int version) {
        if (version <= 0) {
            return VersionStatus.INVALID;
        }
        if (version < CURRENT_VERSION) {
            return VersionStatus.UNSUPPORTED_OLDER;
        }
        if (version > CURRENT_VERSION) {
            return VersionStatus.UNSUPPORTED_NEWER;
        }
        return VersionStatus.CURRENT;
    }

    public enum VersionStatus {
        CURRENT,
        INVALID,
        UNSUPPORTED_OLDER,
        UNSUPPORTED_NEWER
    }
}
