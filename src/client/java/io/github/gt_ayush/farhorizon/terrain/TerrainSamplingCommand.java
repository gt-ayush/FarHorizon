package io.github.gt_ayush.farhorizon.terrain;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.gt_ayush.farhorizon.FarHorizon;
import java.util.ArrayList;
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
    private static final int INTERACTIVE_PRIORITY = 100;
    private static final PriorityTaskExecutor WORKERS =
            new PriorityTaskExecutor(1, 8, "FarHorizon-terrain-sampler");
    private static final Set<Future<TerrainHeightGrid>> ACTIVE_TASKS =
            ConcurrentHashMap.newKeySet();

    private TerrainSamplingCommand() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(LiteralArgumentBuilder.<FabricClientCommandSource>literal("farhorizon")
                        .then(LiteralArgumentBuilder.<FabricClientCommandSource>literal("sample")
                                .executes(context -> requestSample(context.getSource())))));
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

        Callable<TerrainHeightGrid> task = createTask(
                dimension,
                originX,
                originZ,
                minY,
                height,
                seed,
                registryAccess,
                noiseGenerator,
                settings);

        Future<TerrainHeightGrid> submittedTask;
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

    private static Callable<TerrainHeightGrid> createTask(
            Identifier dimension,
            int originX,
            int originZ,
            int minY,
            int height,
            long seed,
            RegistryAccess registryAccess,
            NoiseBasedChunkGenerator generator,
            NoiseGeneratorSettings settings) {
        return () -> {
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
        };
    }

    private static void completeTask(
            Minecraft client,
            ClientLevel clientLevel,
            FabricClientCommandSource source,
            Identifier dimension,
            Future<TerrainHeightGrid> task) {
        synchronized (ACTIVE_TASKS) {
            ACTIVE_TASKS.remove(task);
        }
        try {
            TerrainHeightGrid grid = task.get();
            client.execute(() -> {
                if (client.level == clientLevel && client.player != null) {
                    TerrainMeshRenderer.show(grid);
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
        List<Future<TerrainHeightGrid>> tasks;
        synchronized (ACTIVE_TASKS) {
            tasks = new ArrayList<>(ACTIVE_TASKS);
            ACTIVE_TASKS.clear();
        }
        tasks.forEach(task -> task.cancel(true));
    }

    private static void stopWorkers() {
        WORKERS.shutdownNow();
    }
}
