package io.github.gt_ayush.farhorizon.coordinate;

import java.util.Objects;
import net.minecraft.resources.Identifier;

public record ChunkCoordinate(Identifier dimension, int x, int z) {
    public static final int CHUNK_SIZE_BLOCKS = 16;

    public ChunkCoordinate {
        Objects.requireNonNull(dimension, "dimension");
    }

    public static ChunkCoordinate fromBlockCoordinates(
            Identifier dimension,
            int blockX,
            int blockZ) {
        return new ChunkCoordinate(
                dimension,
                Math.floorDiv(blockX, CHUNK_SIZE_BLOCKS),
                Math.floorDiv(blockZ, CHUNK_SIZE_BLOCKS));
    }

    public RegionCoordinate region() {
        return RegionCoordinate.fromChunk(this);
    }

    public int minimumBlockX() {
        return Math.multiplyExact(x, CHUNK_SIZE_BLOCKS);
    }

    public int minimumBlockZ() {
        return Math.multiplyExact(z, CHUNK_SIZE_BLOCKS);
    }
}
