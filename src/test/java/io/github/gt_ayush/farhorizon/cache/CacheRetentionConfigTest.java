package io.github.gt_ayush.farhorizon.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CacheRetentionConfigTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void savesAndReloadsRetentionSettings() throws IOException {
        Path path = temporaryDirectory.resolve("farhorizon").resolve("cache-retention.json");
        CacheRetentionConfig config = CacheRetentionConfig.defaults();
        config.maxDiskBytes(1024);
        config.expirationDays(30);
        config.save(path);

        CacheRetentionConfig reloaded = CacheRetentionConfig.load(path);
        assertEquals(1024, reloaded.maxDiskBytes());
        assertEquals(30, reloaded.expirationDays());
        assertEquals(new CacheRetentionPolicy(1024, 30), reloaded.policy());
    }

    @Test
    void missingConfigUsesUnlimitedDefaults() throws IOException {
        CacheRetentionConfig config = CacheRetentionConfig.load(
                temporaryDirectory.resolve("missing.json"));
        assertEquals(new CacheRetentionPolicy(
                        CacheRetentionPolicy.UNLIMITED,
                        -1),
                config.policy());
    }

    @Test
    void malformedConfigIsRejected() throws IOException {
        Path path = temporaryDirectory.resolve("cache-retention.json");
        Files.writeString(path, "{not-json");

        assertThrows(IOException.class, () -> CacheRetentionConfig.load(path));
    }

    @Test
    void invalidPolicyValuesAreRejected() {
        CacheRetentionConfig config = CacheRetentionConfig.defaults();
        config.maxDiskBytes(-2);

        assertThrows(IOException.class,
                () -> config.save(temporaryDirectory.resolve("cache-retention.json")));
    }
}
