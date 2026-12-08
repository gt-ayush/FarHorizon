package io.github.gt_ayush.farhorizon.terrain;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.gt_ayush.farhorizon.FarHorizon;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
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
    private static final int EAST_OFFSET_BLOCKS = 128;
    private static final ThreadPoolExecutor WORKERS = new ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1),
            task -> {
                Thread thread = new Thread(task, "FarHorizon-terrain-sampler");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());
    private static final AtomicReference<FutureTask<TerrainHeightGrid>> ACTIVE_TASK =
            new AtomicReference<>();

    private TerrainSamplingCommand() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(LiteralArgumentBuilder.<FabricClientCommandSource>literal("farhorizon")
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("sample")
                                .executes(context -> requestSample(context.getSource())))));
        ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> cancelActiveTask());
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register(
                (client, level) -> cancelActiveTask());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> stopWorkers());
    }

    private static int requestSample(FabricClientCommandSource source) {
        Minecraft client = source.getClient();
        ClientLevel clientLevel = source.getLevel();
        MinecraftServer server = client.getSingleplayerServer();
        if (clientLevel == null || source.getPlayer() == null || server == null) {
            source.sendError(Component.literal(
                    "Terrain sampling currently requires an active singleplayer world."));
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
        NoiseGeneratorSettings settings = noiseGenerator.generatorSettings().value();

        FutureTask<TerrainHeightGrid> task = createTask(
                client,
                clientLevel,
                source,
                dimension,
                originX,
                originZ,
                minY,
                height,
                seed,
                registryAccess,
                noiseGenerator,
                settings);
        if (!ACTIVE_TASK.compareAndSet(null, task)) {
            source.sendError(Component.literal(
                    "A terrain sample is already running; wait for it to finish."));
            return 0;
        }

        try {
            WORKERS.execute(task);
        } catch (RejectedExecutionException exception) {
            ACTIVE_TASK.compareAndSet(task, null);
            LOGGER.warn("Terrain sample request was rejected because the worker is busy", exception);
            source.sendError(Component.literal(
                    "The terrain sampler is busy; wait briefly and try again."));
            return 0;
        }

        source.sendFeedback(Component.literal(
                "Sampling 64 base-height columns in " + dimension + " off-thread."));
        return 1;
    }

    private static FutureTask<TerrainHeightGrid> createTask(
            Minecraft client,
            ClientLevel clientLevel,
            FabricClientCommandSource source,
            Identifier dimension,
            int originX,
            int originZ,
            int minY,
            int height,
            long seed,
            RegistryAccess registryAccess,
            NoiseBasedChunkGenerator generator,
            NoiseGeneratorSettings settings) {
        return new FutureTask<>(() -> {
            RandomState randomState = RandomState.create(
                    registryAccess.lookupOrThrow(Registries.NOISE), seed, settings);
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
        }) {
            @Override
            protected void done() {
                ACTIVE_TASK.compareAndSet(this, null);
                try {
                    TerrainHeightGrid grid = get();
                    client.execute(() -> {
                        if (client.level == clientLevel && client.player != null) {
                            source.sendFeedback(Component.literal(formatResult(grid)));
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
        };
    }

    private static String formatResult(TerrainHeightGrid grid) {
        int minimumHeight = Integer.MAX_VALUE;
        int maximumHeight = Integer.MIN_VALUE;
        for (int height : grid.heights()) {
            minimumHeight = Math.min(minimumHeight, height);
            maximumHeight = Math.max(maximumHeight, height);
        }
        return "Sampled " + grid.heights().size() + " base columns in "
                + grid.dimension() + " from (" + grid.originX() + ", " + grid.originZ()
                + "); height range " + minimumHeight + ".." + maximumHeight
                + "; fingerprint " + grid.fingerprint().substring(0, 12);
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

    private static void cancelActiveTask() {
        FutureTask<TerrainHeightGrid> task = ACTIVE_TASK.getAndSet(null);
        if (task != null) {
            task.cancel(true);
            WORKERS.remove(task);
        }
    }

    private static void stopWorkers() {
        cancelActiveTask();
        WORKERS.shutdownNow();
    }
}
