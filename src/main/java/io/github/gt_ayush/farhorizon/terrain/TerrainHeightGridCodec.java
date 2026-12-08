package io.github.gt_ayush.farhorizon.terrain;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Objects;
import net.minecraft.resources.Identifier;

public final class TerrainHeightGridCodec {
    static final int MAGIC = 0x46484700;
    static final int FORMAT_VERSION = 1;

    private TerrainHeightGridCodec() {
    }

    public static byte[] encode(TerrainHeightGrid grid) {
        Objects.requireNonNull(grid, "grid");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(MAGIC);
            output.writeInt(FORMAT_VERSION);
            output.writeUTF(grid.dimension().toString());
            output.writeInt(grid.originX());
            output.writeInt(grid.originZ());
            output.writeInt(grid.width());
            output.writeInt(grid.depth());
            output.writeInt(grid.spacingBlocks());
            output.writeInt(grid.heights().size());
            for (int height : grid.heights()) {
                output.writeInt(height);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not encode terrain height grid", exception);
        }
        return bytes.toByteArray();
    }

    public static TerrainHeightGrid decode(byte[] encoded) throws IOException {
        Objects.requireNonNull(encoded, "encoded");
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(encoded))) {
            int magic = input.readInt();
            int formatVersion = input.readInt();
            if (formatVersion != FORMAT_VERSION) {
                throw new UnsupportedFormatException(formatVersion);
            }
            if (magic != MAGIC) {
                throw new IOException("Invalid terrain height grid marker");
            }

            Identifier dimension;
            try {
                dimension = Identifier.parse(input.readUTF());
            } catch (IllegalArgumentException exception) {
                throw new IOException("Invalid terrain height grid dimension", exception);
            }

            int originX = input.readInt();
            int originZ = input.readInt();
            int width = input.readInt();
            int depth = input.readInt();
            int spacingBlocks = input.readInt();
            int sampleCount = input.readInt();

            int expectedSampleCount;
            try {
                expectedSampleCount = TerrainHeightGrid.validateShape(
                        originX, originZ, width, depth, spacingBlocks);
            } catch (IllegalArgumentException | ArithmeticException exception) {
                throw new IOException("Invalid terrain height grid shape", exception);
            }
            if (sampleCount != expectedSampleCount) {
                throw new IOException("Terrain height grid sample count does not match its shape");
            }

            ArrayList<Integer> heights = new ArrayList<>(sampleCount);
            for (int index = 0; index < sampleCount; index++) {
                heights.add(input.readInt());
            }
            if (input.read() != -1) {
                throw new IOException("Terrain height grid contains trailing bytes");
            }

            return new TerrainHeightGrid(
                    dimension, originX, originZ, width, depth, spacingBlocks, heights);
        } catch (EOFException exception) {
            throw new IOException("Terrain height grid payload is incomplete", exception);
        }
    }

    public static final class UnsupportedFormatException extends IOException {
        private final int formatVersion;

        private UnsupportedFormatException(int formatVersion) {
            super("Terrain height grid format " + formatVersion + " is not supported");
            this.formatVersion = formatVersion;
        }

        public int formatVersion() {
            return formatVersion;
        }
    }
}
