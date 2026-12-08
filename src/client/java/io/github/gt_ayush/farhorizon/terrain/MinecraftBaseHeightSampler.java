package io.github.gt_ayush.farhorizon.terrain;

import java.util.Objects;
import java.util.function.IntBinaryOperator;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

public final class MinecraftBaseHeightSampler implements IntBinaryOperator {
    private final ChunkGenerator chunkGenerator;
    private final LevelHeightAccessor heightAccessor;
    private final RandomState randomState;

    public MinecraftBaseHeightSampler(
            ChunkGenerator chunkGenerator,
            LevelHeightAccessor heightAccessor,
            RandomState randomState) {
        this.chunkGenerator = Objects.requireNonNull(chunkGenerator, "chunkGenerator");
        this.heightAccessor = Objects.requireNonNull(heightAccessor, "heightAccessor");
        this.randomState = Objects.requireNonNull(randomState, "randomState");
    }

    @Override
    public int applyAsInt(int blockX, int blockZ) {
        return chunkGenerator.getBaseHeight(
                blockX,
                blockZ,
                Heightmap.Types.WORLD_SURFACE_WG,
                heightAccessor,
                randomState);
    }
}
