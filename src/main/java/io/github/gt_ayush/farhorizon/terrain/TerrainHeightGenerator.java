package io.github.gt_ayush.farhorizon.terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.IntBinaryOperator;
import net.minecraft.resources.Identifier;

public final class TerrainHeightGenerator {
    private TerrainHeightGenerator() {
    }

    public static TerrainHeightGrid generate(
            Identifier dimension,
            int originX,
            int originZ,
            int width,
            int depth,
            int spacingBlocks,
            IntBinaryOperator baseHeightSampler) {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(baseHeightSampler, "baseHeightSampler");

        int sampleCount = TerrainHeightGrid.validateShape(
                originX, originZ, width, depth, spacingBlocks);
        List<Integer> heights = new ArrayList<>(sampleCount);
        for (int row = 0; row < depth; row++) {
            int z = Math.addExact(originZ, Math.multiplyExact(row, spacingBlocks));
            for (int column = 0; column < width; column++) {
                int x = Math.addExact(originX, Math.multiplyExact(column, spacingBlocks));
                heights.add(baseHeightSampler.applyAsInt(x, z));
            }
        }

        return new TerrainHeightGrid(
                dimension, originX, originZ, width, depth, spacingBlocks, heights);
    }
}
