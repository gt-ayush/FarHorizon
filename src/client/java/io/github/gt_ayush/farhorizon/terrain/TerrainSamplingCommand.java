package io.github.gt_ayush.farhorizon.terrain;

import com.google.gson.JsonElement;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.serialization.JsonOps;
import io.github.gt_ayush.farhorizon.FarHorizon;
import io.github.gt_ayush.farhorizon.cache.PackedRegionRecord;
import io.github.gt_ayush.farhorizon.cache.RegionCacheKey;
import io.github.gt_ayush.farhorizon.cache.RegionFileCache;
import io.github.gt_ayush.farhorizon.cache.CacheRetentionConfig;
import io.github.gt_ayush.farhorizon.cache.CacheRetentionPolicy;
import io.github.gt_ayush.farhorizon.coordinate.ChunkCoordinate;
import io.github.gt_ayush.farhorizon.protocol.CacheSchema;
import io.github.gt_ayush.farhorizon.protocol.GenerationInputs;
import io.github.gt_ayush.farhorizon.registry.RegistryManifest;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class TerrainSamplingCommand {
    private static final Logger LOGGER = LoggerFactory.getLogger(FarHorizon.MOD_ID);
    private static final int GRID_WIDTH = 8;
    private static final int GRID_DEPTH = 8;
    private static final int SAMPLE_SPACING_BLOCKS = 16;
    private static final int SAMPLE_LOD_LEVEL = 0;
    private static final int SAMPLE_PROFILE_VERSION = 1;
    private static final int EAST_OFFSET_BLOCKS = 128;
    private static final int INTERACTIVE_PRIORITY = 100;
    private static final RegionFileCache TERRAIN_CACHE = new RegionFileCache(
            FabricLoader.getInstance().getGameDir().resolve("farhorizon").resolve("cache"));
    private static final CacheRetentionPolicy CACHE_RETENTION = loadRetentionPolicy();
    private static volatile RegionCacheKey lastSampleKey;
    private static final PriorityTaskExecutor WORKERS =
            new PriorityTaskExecutor(1, 8, "FarHorizon-terrain-sampler");
    private static final Set<Future<TerrainSamplingResult>> ACTIVE_TASKS =
            ConcurrentHashMap.newKeySet();

    private TerrainSamplingCommand() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(LiteralArgumentBuilder.<FabricClientCommandSource>literal("farhorizon")
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("sample")
                                .executes(context -> requestSample(context.getSource())))
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("cache")
                                .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("status")
                                        .executes(context -> cacheStatus(context.getSource())))
                                .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("pin")
                                        .executes(context -> pinLastSample(context.getSource())))
                                .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("unpin")
                                        .executes(context -> unpinLastSample(context.getSource())))
                                .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("prune")
                                        .executes(context -> pruneCache(context.getSource()))))));
        ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> cancelActiveTasks());
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register(
                (client, level) -> cancelActiveTasks());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> stopWorkers());
    }

    private static int requestSample(FabricClientCommandSource source) {
        Minecraft client = source.getClient();
        ClientLevel clientLevel = source.getLevel();
        MinecraftServer server = client.getSingleplayerServer();
        if (clientLevel == null || source.getPlayer() == null) {
            source.sendError(Component.literal(
                    "Terrain sampling requires an active world."));
            return 0;
        }
        if (server == null) {
            source.sendError(Component.literal(
                    "Terrain preview sampling currently works only in singleplayer. "
                            + "Multiplayer terrain generation and synchronization are not implemented yet."));
            return 0;
        }

        ServerLevel serverLevel = server.getLevel(clientLevel.dimension());
        if (serverLevel == null) {
            source.sendError(Component.literal("The active server dimension is unavailable."));
            return 0;
        }

        ChunkGenerator generator = serverLevel.getChunkSource().getGenerator();
        if (!(generator instanceof NoiseBasedChunkGenerator noiseGenerator)) {
            source.sendError(Component.literal(
                    "Terrain sampling currently supports noise-based generators only."));
            return 0;
        }

        int originX;
        int originZ;
        try {
            originX = Math.addExact(
                    source.getPlayer().blockPosition().getX(), EAST_OFFSET_BLOCKS);
            originZ = Math.subtractExact(
                    source.getPlayer().blockPosition().getZ(),
                    (GRID_DEPTH - 1) * SAMPLE_SPACING_BLOCKS / 2);
        } catch (ArithmeticException exception) {
            source.sendError(Component.literal(
                    "The sample area is outside supported block-coordinate bounds."));
            return 0;
        }

        Identifier dimension = clientLevel.dimension().identifier();
        int minY = serverLevel.getMinY();
        int height = serverLevel.getHeight();
        long seed = serverLevel.getSeed();
        RegistryAccess registryAccess = serverLevel.registryAccess();
        Holder<NoiseGeneratorSettings> settings = noiseGenerator.generatorSettings();

        Callable<TerrainSamplingResult> task = createTask(
                dimension,
                originX,
                originZ,
                minY,
                height,
                seed,
                registryAccess,
                noiseGenerator,
                settings);

        Future<TerrainSamplingResult> submittedTask;
        try {
            synchronized (ACTIVE_TASKS) {
                submittedTask = WORKERS.submit(
                        INTERACTIVE_PRIORITY,
                        task,
                        completed -> completeTask(client, clientLevel, source, dimension, completed));
                ACTIVE_TASKS.add(submittedTask);
            }
        } catch (RejectedExecutionException exception) {
            LOGGER.warn("Terrain sample request was rejected because the worker queue is full", exception);
            source.sendError(Component.literal(
                    "The terrain sample queue is full; wait for a sample to finish and try again."));
            return 0;
        }

        source.sendFeedback(Component.literal(
                "Submitted a 64-column base-height sample in " + dimension + " off-thread."));
        return 1;
    }

    private static Callable<TerrainSamplingResult> createTask(
            Identifier dimension,
            int originX,
            int originZ,
            int minY,
            int height,
            long seed,
            RegistryAccess registryAccess,
            NoiseBasedChunkGenerator generator,
            Holder<NoiseGeneratorSettings> settings) {
        return () -> {
            GenerationInputs generationInputs = new GenerationInputs(
                    dimension,
                    fingerprintSeed(seed),
                    RegistryManifest.capture(registryAccess).fingerprint(),
                    fingerprintGeneratorSettings(registryAccess, settings));
            String profileFingerprint = fingerprintSampleProfile(
                    originX, originZ, minY, height);
            RegionCacheKey key = new RegionCacheKey(
                    generationInputs,
                    ChunkCoordinate.fromBlockCoordinates(dimension, originX, originZ).region(),
                    SAMPLE_LOD_LEVEL,
                    profileFingerprint);
            lastSampleKey = key;

            RegionFileCache.ReadThroughResult cached;
            try {
                cached = TERRAIN_CACHE.getOrGenerate(
                        key,
                        () -> new PackedRegionRecord(
                                CacheSchema.CURRENT_VERSION,
                                key,
                                TerrainHeightGridCodec.encode(generateGrid(
                                        dimension,
                                        originX,
                                        originZ,
                                        minY,
                                        height,
                                        seed,
                                        registryAccess,
                                        generator,
                                        settings))));
                TERRAIN_CACHE.applyRetention(CACHE_RETENTION, System.currentTimeMillis());
            } catch (RegionFileCache.CorruptRegionException exception) {
                return regenerateAndReplace(
                        key,
                        dimension,
                        originX,
                        originZ,
                        minY,
                        height,
                        seed,
                        registryAccess,
                        generator,
                        settings,
                        exception.getCause().getMessage());
            }

            try {
                TerrainHeightGrid grid = decodeCachedGrid(
                        cached.record(), dimension, originX, originZ);
                return new TerrainSamplingResult(grid, cached.cacheHit());
            } catch (TerrainHeightGridCodec.UnsupportedFormatException exception) {
                throw exception;
            } catch (IOException exception) {
                if (!cached.cacheHit()) {
                    throw exception;
                }
                return regenerateAndReplace(
                        key,
                        dimension,
                        originX,
                        originZ,
                        minY,
                        height,
                        seed,
                        registryAccess,
                        generator,
                        settings,
                        exception.getMessage());
            }
        };
    }

    private static TerrainHeightGrid generateGrid(
            Identifier dimension,
            int originX,
            int originZ,
            int minY,
            int height,
            long seed,
            RegistryAccess registryAccess,
            NoiseBasedChunkGenerator generator,
            Holder<NoiseGeneratorSettings> settings) {
        RandomState randomState = RandomState.create(
                registryAccess.lookupOrThrow(Registries.NOISE), seed, settings.value());
        MinecraftBaseHeightSampler sampler = new MinecraftBaseHeightSampler(
                generator,
                LevelHeightAccessor.create(minY, height),
                randomState);
        return TerrainHeightGenerator.generate(
                dimension,
                originX,
                originZ,
                GRID_WIDTH,
                GRID_DEPTH,
                SAMPLE_SPACING_BLOCKS,
                sampler);
    }

    private static TerrainSamplingResult regenerateAndReplace(
            RegionCacheKey key,
            Identifier dimension,
            int originX,
            int originZ,
            int minY,
            int height,
            long seed,
            RegistryAccess registryAccess,
            NoiseBasedChunkGenerator generator,
            Holder<NoiseGeneratorSettings> settings,
            String reason) throws IOException {
        LOGGER.warn("Corrupt terrain cache entry for {} region ({}, {}): {}; regenerating",
                dimension, key.region().x(), key.region().z(), reason);
        TerrainHeightGrid grid = generateGrid(
                dimension,
                originX,
                originZ,
                minY,
                height,
                seed,
                registryAccess,
                generator,
                settings);
        TERRAIN_CACHE.write(new PackedRegionRecord(
                CacheSchema.CURRENT_VERSION, key, TerrainHeightGridCodec.encode(grid)));
        return new TerrainSamplingResult(grid, false);
    }

    private static TerrainHeightGrid decodeCachedGrid(
            PackedRegionRecord record,
            Identifier dimension,
            int originX,
            int originZ) throws IOException {
        TerrainHeightGrid grid = TerrainHeightGridCodec.decode(record.packedPayload());
        if (!grid.dimension().equals(dimension)
                || grid.originX() != originX
                || grid.originZ() != originZ
                || grid.width() != GRID_WIDTH
                || grid.depth() != GRID_DEPTH
                || grid.spacingBlocks() != SAMPLE_SPACING_BLOCKS) {
            throw new java.io.IOException("Cached terrain grid does not match the requested sample profile");
        }
        return grid;
    }

    private static String fingerprintSeed(long seed) {
        return fingerprint("farhorizon:world-seed", ByteBuffer.allocate(Long.BYTES).putLong(seed).array());
    }

    private static String fingerprintGeneratorSettings(
            RegistryAccess registryAccess,
            Holder<NoiseGeneratorSettings> settings) {
        JsonElement encodedSettings = NoiseGeneratorSettings.DIRECT_CODEC
                .encodeStart(RegistryOps.create(JsonOps.INSTANCE, registryAccess), settings.value())
                .resultOrPartial(message -> LOGGER.error(
                        "Could not encode world-generation settings for the terrain cache"))
                .orElseThrow(() -> new IllegalStateException(
                        "Could not fingerprint current world-generation settings"));

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, "farhorizon:worldgen-settings");
            updateString(digest, SharedConstants.getCurrentVersion().name());
            updateString(digest, encodedSettings.toString());
            List<String> modVersions = FabricLoader.getInstance().getAllMods().stream()
                    .map(mod -> mod.getMetadata().getId() + "@"
                            + mod.getMetadata().getVersion().getFriendlyString())
                    .sorted()
                    .toList();
            updateInt(digest, modVersions.size());
            modVersions.forEach(version -> updateString(digest, version));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("The Java runtime does not provide SHA-256", exception);
        }
    }

    private static String fingerprintSampleProfile(int originX, int originZ, int minY, int height) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, "farhorizon:terrain-sample-profile");
            updateInt(digest, SAMPLE_PROFILE_VERSION);
            updateInt(digest, originX);
            updateInt(digest, originZ);
            updateInt(digest, GRID_WIDTH);
            updateInt(digest, GRID_DEPTH);
            updateInt(digest, SAMPLE_SPACING_BLOCKS);
            updateInt(digest, minY);
            updateInt(digest, height);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("The Java runtime does not provide SHA-256", exception);
        }
    }

    private static String fingerprint(String domain, byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, domain);
            digest.update(bytes);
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

    private static CacheRetentionPolicy loadRetentionPolicy() {
        Path configPath = FabricLoader.getInstance().getGameDir()
                .resolve("farhorizon")
                .resolve("cache-retention.json");
        try {
            return CacheRetentionConfig.load(configPath).policy();
        } catch (IOException exception) {
            LOGGER.error("Could not load cache retention configuration; using unlimited defaults",
                    exception);
            return CacheRetentionPolicy.unlimited();
        }
    }

    private static int cacheStatus(FabricClientCommandSource source) {
        RegionCacheKey key = lastSampleKey;
        String limit = CACHE_RETENTION.hasDiskLimit()
                ? CACHE_RETENTION.maxDiskBytes() + " bytes"
                : "unlimited";
        String expiration = CACHE_RETENTION.hasExpiration()
                ? CACHE_RETENTION.expirationDays() + " days"
                : "unlimited";
        boolean pinned = false;
        if (key != null) {
            try {
                pinned = TERRAIN_CACHE.isPinned(key);
            } catch (IOException exception) {
                LOGGER.error("Could not inspect the pinned state of the last terrain sample",
                        exception);
            }
        }
        source.sendFeedback(Component.literal(
                "Cache retention: disk " + limit + "; expiration " + expiration
                        + "; last sample " + (key == null ? "not available" : (pinned ? "pinned" : "unpinned"))));
        return 1;
    }

    private static int pinLastSample(FabricClientCommandSource source) {
        RegionCacheKey key = lastSampleKey;
        if (key == null) {
            source.sendError(Component.literal(
                    "Run /farhorizon sample before pinning the cache entry."));
            return 0;
        }
        try {
            TERRAIN_CACHE.pin(key);
            source.sendFeedback(Component.literal(
                    "Pinned the last terrain cache entry."));
            return 1;
        } catch (IOException exception) {
            LOGGER.error("Could not pin the last terrain cache entry", exception);
            source.sendError(Component.literal("Could not pin the terrain cache entry."));
            return 0;
        }
    }

    private static int unpinLastSample(FabricClientCommandSource source) {
        RegionCacheKey key = lastSampleKey;
        if (key == null) {
            source.sendError(Component.literal(
                    "Run /farhorizon sample before unpinning the cache entry."));
            return 0;
        }
        try {
            TERRAIN_CACHE.unpin(key);
            source.sendFeedback(Component.literal(
                    "Unpinned the last terrain cache entry."));
            return 1;
        } catch (IOException exception) {
            LOGGER.error("Could not unpin the last terrain cache entry", exception);
            source.sendError(Component.literal("Could not unpin the terrain cache entry."));
            return 0;
        }
    }

    private static int pruneCache(FabricClientCommandSource source) {
        try {
            RegionFileCache.RetentionResult result =
                    TERRAIN_CACHE.applyRetention(CACHE_RETENTION, System.currentTimeMillis());
            source.sendFeedback(Component.literal(
                    "Cache prune removed " + result.evictedEntries() + " entries ("
                            + result.evictedBytes() + " bytes); "
                            + result.remainingBytes() + " bytes remain."));
            return 1;
        } catch (IOException exception) {
            LOGGER.error("Could not prune the terrain cache", exception);
            source.sendError(Component.literal("Could not prune the terrain cache."));
            return 0;
        }
    }

    private static void completeTask(
            Minecraft client,
            ClientLevel clientLevel,
            FabricClientCommandSource source,
            Identifier dimension,
            Future<TerrainSamplingResult> task) {
        synchronized (ACTIVE_TASKS) {
            ACTIVE_TASKS.remove(task);
        }
        try {
            TerrainSamplingResult result = task.get();
            client.execute(() -> {
                if (client.level == clientLevel && client.player != null) {
                    TerrainMeshRenderer.show(result.grid());
                    source.sendFeedback(Component.literal(formatResult(result)));
                }
            });
        } catch (CancellationException exception) {
            LOGGER.debug("Terrain sample was cancelled after the client world changed");
        } catch (ExecutionException exception) {
            LOGGER.error("Terrain sampling failed for {}", dimension, exception.getCause());
            client.execute(() -> sendFailure(client, clientLevel, source));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            LOGGER.error("Terrain sample result could not be collected", exception);
            client.execute(() -> sendFailure(client, clientLevel, source));
        }
    }

    private static String formatResult(TerrainSamplingResult result) {
        TerrainHeightGrid grid = result.grid();
        int minimumHeight = Integer.MAX_VALUE;
        int maximumHeight = Integer.MIN_VALUE;
        for (int height : grid.heights()) {
            minimumHeight = Math.min(minimumHeight, height);
            maximumHeight = Math.max(maximumHeight, height);
        }
        return "Sampled " + grid.heights().size() + " base columns in "
                + grid.dimension() + " from (" + grid.originX() + ", " + grid.originZ()
                + "); height range " + minimumHeight + ".." + maximumHeight
                + (result.cacheHit() ? "; cache hit" : "; generated and cached")
                + "; fingerprint " + grid.fingerprint().substring(0, 12)
                + "; preview mesh prepared";
    }

    private static void sendFailure(
            Minecraft client,
            ClientLevel clientLevel,
            FabricClientCommandSource source) {
        if (client.level == clientLevel && client.player != null) {
            source.sendError(Component.literal(
                    "Terrain sampling failed; see latest.log for details."));
        }
    }

    private static void cancelActiveTasks() {
        List<Future<TerrainSamplingResult>> tasks;
        synchronized (ACTIVE_TASKS) {
            tasks = new ArrayList<>(ACTIVE_TASKS);
            ACTIVE_TASKS.clear();
        }
        tasks.forEach(task -> task.cancel(true));
    }

    private static void stopWorkers() {
        WORKERS.shutdownNow();
    }

    private record TerrainSamplingResult(TerrainHeightGrid grid, boolean cacheHit) {
    }
}
