package io.github.gt_ayush.farhorizon.terrain;

import java.util.List;
import java.util.Objects;
import net.minecraft.resources.Identifier;

public record TerrainHeightGrid(
        Identifier dimension,
        int originX,
        int originZ,
        int width,
        int depth,
        int spacingBlocks,
        List<Integer> heights) {
    public static final int MAX_SAMPLE_COUNT = 64;

    public TerrainHeightGrid {
        Objects.requireNonNull(dimension, "dimension");
        int sampleCount = validateShape(originX, originZ, width, depth, spacingBlocks);
        Objects.requireNonNull(heights, "heights");
        if (heights.size() != sampleCount) {
            throw new IllegalArgumentException(
                    "Expected " + sampleCount + " height samples, got " + heights.size());
        }
        heights = List.copyOf(heights);
    }

    public int heightAt(int column, int row) {
        if (column < 0 || column >= width || row < 0 || row >= depth) {
            throw new IndexOutOfBoundsException(
                    "Grid coordinates outside bounds: column=" + column + ", row=" + row);
        }
        return heights.get(row * width + column);
    }

    static int validateShape(int originX, int originZ, int width, int depth, int spacingBlocks) {
        if (width <= 0 || depth <= 0) {
            throw new IllegalArgumentException("Grid width and depth must be positive");
        }
        if (spacingBlocks <= 0) {
            throw new IllegalArgumentException("Sample spacing must be positive");
        }

        long sampleCount = (long) width * depth;
        if (sampleCount > MAX_SAMPLE_COUNT) {
            throw new IllegalArgumentException(
                    "Terrain height grid exceeds the limit of " + MAX_SAMPLE_COUNT + " samples");
        }

        Math.addExact(originX, Math.multiplyExact(width - 1, spacingBlocks));
        Math.addExact(originZ, Math.multiplyExact(depth - 1, spacingBlocks));
        return (int) sampleCount;
    }
}
