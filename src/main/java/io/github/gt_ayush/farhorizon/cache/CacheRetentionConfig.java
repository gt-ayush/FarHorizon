package io.github.gt_ayush.farhorizon.cache;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public final class CacheRetentionConfig {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .create();

    private long maxDiskBytes = CacheRetentionPolicy.UNLIMITED;
    private int expirationDays = -1;

    private CacheRetentionConfig() {
    }

    public static CacheRetentionConfig defaults() {
        return new CacheRetentionConfig();
    }

    public static CacheRetentionConfig load(Path path) throws IOException {
        if (!Files.isRegularFile(path)) {
            return defaults();
        }
        try {
            CacheRetentionConfig config = GSON.fromJson(
                    Files.readString(path),
                    CacheRetentionConfig.class);
            if (config == null) {
                throw new IOException("Cache retention configuration is empty");
            }
            config.validate();
            return config;
        } catch (JsonParseException exception) {
            throw new IOException("Cache retention configuration is malformed", exception);
        }
    }

    public void save(Path path) throws IOException {
        validate();
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(this) + System.lineSeparator(),
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE);
    }

    public CacheRetentionPolicy policy() {
        return new CacheRetentionPolicy(maxDiskBytes, expirationDays);
    }

    public long maxDiskBytes() {
        return maxDiskBytes;
    }

    public void maxDiskBytes(long maxDiskBytes) {
        this.maxDiskBytes = maxDiskBytes;
    }

    public int expirationDays() {
        return expirationDays;
    }

    public void expirationDays(int expirationDays) {
        this.expirationDays = expirationDays;
    }

    private void validate() throws IOException {
        try {
            policy();
        } catch (IllegalArgumentException exception) {
            throw new IOException("Invalid cache retention configuration", exception);
        }
    }
}
