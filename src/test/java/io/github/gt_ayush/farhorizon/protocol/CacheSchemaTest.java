package io.github.gt_ayush.farhorizon.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CacheSchemaTest {
    @Test
    void classifiesCurrentInvalidAndFutureVersionsWithoutTreatingThemAsReadable() {
        assertEquals(CacheSchema.VersionStatus.CURRENT,
                CacheSchema.classifyVersion(CacheSchema.CURRENT_VERSION));
        assertEquals(CacheSchema.VersionStatus.INVALID, CacheSchema.classifyVersion(0));
        assertEquals(CacheSchema.VersionStatus.INVALID, CacheSchema.classifyVersion(-1));
        assertEquals(CacheSchema.VersionStatus.UNSUPPORTED_NEWER,
                CacheSchema.classifyVersion(CacheSchema.CURRENT_VERSION + 1));
    }
}
