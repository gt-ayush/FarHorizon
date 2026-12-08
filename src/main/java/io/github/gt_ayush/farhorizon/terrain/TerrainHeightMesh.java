package io.github.gt_ayush.farhorizon.terrain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.resources.Identifier;

public record TerrainHeightMesh(Identifier dimension, List<Quad> quads) {
    public TerrainHeightMesh {
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(quads, "quads");
        if (quads.size() > 49) {
            throw new IllegalArgumentException("Terrain mesh exceeds the 8x8 grid limit");
        }
        quads = List.copyOf(quads);
    }

    public static TerrainHeightMesh fromGrid(TerrainHeightGrid grid) {
        Objects.requireNonNull(grid, "grid");
        List<Quad> quads = new ArrayList<>(
                Math.max(0, grid.width() - 1) * Math.max(0, grid.depth() - 1));
        for (int row = 0; row < grid.depth() - 1; row++) {
            int z = Math.addExact(
                    grid.originZ(), Math.multiplyExact(row, grid.spacingBlocks()));
            int southZ = Math.addExact(z, grid.spacingBlocks());
            for (int column = 0; column < grid.width() - 1; column++) {
                int x = Math.addExact(
                        grid.originX(), Math.multiplyExact(column, grid.spacingBlocks()));
                int eastX = Math.addExact(x, grid.spacingBlocks());
                quads.add(new Quad(
                        new Vertex(x, grid.heightAt(column, row), z),
                        new Vertex(x, grid.heightAt(column, row + 1), southZ),
                        new Vertex(eastX, grid.heightAt(column + 1, row + 1), southZ),
                        new Vertex(eastX, grid.heightAt(column + 1, row), z)));
            }
        }
        return new TerrainHeightMesh(grid.dimension(), quads);
    }

    public record Vertex(int x, int y, int z) {
    }

    public record Quad(Vertex northWest, Vertex southWest, Vertex southEast, Vertex northEast) {
        public Quad {
            Objects.requireNonNull(northWest, "northWest");
            Objects.requireNonNull(southWest, "southWest");
            Objects.requireNonNull(southEast, "southEast");
            Objects.requireNonNull(northEast, "northEast");
        }
    }
}
