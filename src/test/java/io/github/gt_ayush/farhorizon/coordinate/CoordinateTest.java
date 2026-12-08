package io.github.gt_ayush.farhorizon.coordinate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class CoordinateTest {
    private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld");
    private static final Identifier NETHER = Identifier.parse("minecraft:the_nether");

    @Test
    void blockCoordinatesUseFloorDivisionAtNegativeBoundaries() {
        assertEquals(new ChunkCoordinate(OVERWORLD, -1, -1),
                ChunkCoordinate.fromBlockCoordinates(OVERWORLD, -1, -16));
        assertEquals(new ChunkCoordinate(OVERWORLD, -2, -3),
                ChunkCoordinate.fromBlockCoordinates(OVERWORLD, -17, -33));
        assertEquals(new ChunkCoordinate(OVERWORLD, 1, 2),
                ChunkCoordinate.fromBlockCoordinates(OVERWORLD, 16, 47));
    }

    @Test
    void chunkCoordinatesMapToExpectedRegionsAndLocalOffsets() {
        RegionCoordinate region = new ChunkCoordinate(OVERWORLD, -33, -32).region();

        assertEquals(new RegionCoordinate(OVERWORLD, -2, -1), region);
        assertEquals(31, region.localChunkX(new ChunkCoordinate(OVERWORLD, -33, -32)));
        assertEquals(0, region.localChunkZ(new ChunkCoordinate(OVERWORLD, -33, -32)));
        assertEquals(-64, region.minimumChunkX());
        assertEquals(-33, region.maximumChunkX());
        assertEquals(-32, region.minimumChunkZ());
        assertEquals(-1, region.maximumChunkZ());
    }

    @Test
    void regionBoundariesAndDimensionsAreDistinct() {
        assertEquals(new RegionCoordinate(OVERWORLD, 0, 0),
                new ChunkCoordinate(OVERWORLD, 31, 31).region());
        assertEquals(new RegionCoordinate(OVERWORLD, 1, 1),
                new ChunkCoordinate(OVERWORLD, 32, 32).region());
        assertEquals(new RegionCoordinate(OVERWORLD, -1, -1),
                new ChunkCoordinate(OVERWORLD, -1, -1).region());
        assertFalse(new RegionCoordinate(OVERWORLD, 0, 0)
                .contains(new ChunkCoordinate(NETHER, 0, 0)));
    }

    @Test
    void regionCanConstructItsBoundaryChunksAndRejectsInvalidOffsets() {
        RegionCoordinate region = new RegionCoordinate(OVERWORLD, -1, 1);

        assertTrue(region.contains(region.chunkAt(0, 0)));
        assertTrue(region.contains(region.chunkAt(31, 31)));
        assertEquals(-32, region.chunkAt(0, 0).x());
        assertEquals(63, region.chunkAt(31, 31).z());
        assertThrows(IllegalArgumentException.class, () -> region.chunkAt(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> region.chunkAt(32, 0));
    }

    @Test
    void coordinateEncodingsRoundTripNegativeCoordinatesAndDimensions() throws IOException {
        ChunkCoordinate chunk = new ChunkCoordinate(NETHER, -2_000_001, 1_900_007);
        RegionCoordinate region = chunk.region();

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            CoordinateCodec.writeChunk(output, chunk);
            CoordinateCodec.writeRegion(output, region);
        }

        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            assertEquals(chunk, CoordinateCodec.readChunk(input));
            assertEquals(region, CoordinateCodec.readRegion(input));
            assertEquals(0, input.available());
        }
    }

    @Test
    void codecRejectsUnsupportedVersionsAndMalformedDimensionIdentifiers() throws IOException {
        byte[] unsupportedVersion = {2};
        assertThrows(IOException.class, () -> CoordinateCodec.readChunk(
                new DataInputStream(new ByteArrayInputStream(unsupportedVersion))));

        byte[] malformedDimension = "not a valid id".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeByte(CoordinateCodec.FORMAT_VERSION);
            output.writeShort(malformedDimension.length);
            output.write(malformedDimension);
        }
        assertThrows(IOException.class, () -> CoordinateCodec.readChunk(
                new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))));
    }
}
