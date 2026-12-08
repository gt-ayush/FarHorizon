package io.github.gt_ayush.farhorizon.coordinate;

import java.util.Objects;
import net.minecraft.resources.Identifier;

public record RegionCoordinate(Identifier dimension, int x, int z) {
    public static final int REGION_SIZE_CHUNKS = 32;

    public RegionCoordinate {
        Objects.requireNonNull(dimension, "dimension");
    }

    public static RegionCoordinate fromChunk(ChunkCoordinate chunk) {
        Objects.requireNonNull(chunk, "chunk");
        return new RegionCoordinate(
                chunk.dimension(),
                Math.floorDiv(chunk.x(), REGION_SIZE_CHUNKS),
                Math.floorDiv(chunk.z(), REGION_SIZE_CHUNKS));
    }

    public int minimumChunkX() {
        return Math.multiplyExact(x, REGION_SIZE_CHUNKS);
    }

    public int minimumChunkZ() {
        return Math.multiplyExact(z, REGION_SIZE_CHUNKS);
    }

    public int maximumChunkX() {
        return Math.addExact(minimumChunkX(), REGION_SIZE_CHUNKS - 1);
    }

    public int maximumChunkZ() {
        return Math.addExact(minimumChunkZ(), REGION_SIZE_CHUNKS - 1);
    }

    public boolean contains(ChunkCoordinate chunk) {
        Objects.requireNonNull(chunk, "chunk");
        return dimension.equals(chunk.dimension())
                && Math.floorDiv(chunk.x(), REGION_SIZE_CHUNKS) == x
                && Math.floorDiv(chunk.z(), REGION_SIZE_CHUNKS) == z;
    }

    public int localChunkX(ChunkCoordinate chunk) {
        requireContains(chunk);
        return Math.floorMod(chunk.x(), REGION_SIZE_CHUNKS);
    }

    public int localChunkZ(ChunkCoordinate chunk) {
        requireContains(chunk);
        return Math.floorMod(chunk.z(), REGION_SIZE_CHUNKS);
    }

    public ChunkCoordinate chunkAt(int localX, int localZ) {
        if (localX < 0 || localX >= REGION_SIZE_CHUNKS
                || localZ < 0 || localZ >= REGION_SIZE_CHUNKS) {
            throw new IllegalArgumentException("Local chunk coordinates must be in [0, 31]");
        }

        return new ChunkCoordinate(
                dimension,
                Math.addExact(minimumChunkX(), localX),
                Math.addExact(minimumChunkZ(), localZ));
    }

    private void requireContains(ChunkCoordinate chunk) {
        if (!contains(chunk)) {
            throw new IllegalArgumentException("Chunk is outside region " + this + ": " + chunk);
        }
    }
}
