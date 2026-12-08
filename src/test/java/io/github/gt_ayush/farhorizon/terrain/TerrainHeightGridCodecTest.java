package io.github.gt_ayush.farhorizon.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class TerrainHeightGridCodecTest {
    private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld");

    @Test
    void roundTripsGridShapeAndNegativeCoordinates() throws IOException {
        TerrainHeightGrid grid = new TerrainHeightGrid(
                OVERWORLD, -17, -33, 2, 2, 16, java.util.List.of(63, 70, 65, 81));

        assertEquals(grid, TerrainHeightGridCodec.decode(TerrainHeightGridCodec.encode(grid)));
    }

    @Test
    void rejectsUnsupportedFormatAndTrailingBytes() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(TerrainHeightGridCodec.MAGIC);
            output.writeInt(TerrainHeightGridCodec.FORMAT_VERSION + 1);
        }
        assertThrows(IOException.class, () -> TerrainHeightGridCodec.decode(bytes.toByteArray()));

        byte[] valid = TerrainHeightGridCodec.encode(
                new TerrainHeightGrid(OVERWORLD, 0, 0, 1, 1, 16, java.util.List.of(64)));
        byte[] trailing = java.util.Arrays.copyOf(valid, valid.length + 1);
        assertThrows(IOException.class, () -> TerrainHeightGridCodec.decode(trailing));
    }

    @Test
    void rejectsTruncatedAndMismatchedSampleCounts() throws IOException {
        byte[] valid = TerrainHeightGridCodec.encode(
                new TerrainHeightGrid(OVERWORLD, 0, 0, 1, 1, 16, java.util.List.of(64)));
        assertThrows(IOException.class,
                () -> TerrainHeightGridCodec.decode(java.util.Arrays.copyOf(valid, valid.length - 1)));

        byte[] wrongCount = valid.clone();
        int sampleCountOffset = Integer.BYTES * 7 + 2 + OVERWORLD.toString().length();
        wrongCount[sampleCountOffset + Integer.BYTES - 1] = 2;
        assertThrows(IOException.class, () -> TerrainHeightGridCodec.decode(wrongCount));
    }
}
