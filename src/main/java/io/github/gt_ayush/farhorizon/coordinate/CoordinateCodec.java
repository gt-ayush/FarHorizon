package io.github.gt_ayush.farhorizon.coordinate;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import net.minecraft.IdentifierException;
import net.minecraft.resources.Identifier;

public final class CoordinateCodec {
    public static final int FORMAT_VERSION = 1;
    public static final int MAX_DIMENSION_ID_BYTES = 512;

    private CoordinateCodec() {
    }

    public static void writeChunk(DataOutput output, ChunkCoordinate chunk) throws IOException {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(chunk, "chunk");

        output.writeByte(FORMAT_VERSION);
        writeDimension(output, chunk.dimension());
        output.writeInt(chunk.x());
        output.writeInt(chunk.z());
    }

    public static ChunkCoordinate readChunk(DataInput input) throws IOException {
        Objects.requireNonNull(input, "input");
        requireSupportedVersion(input);

        Identifier dimension = readDimension(input);
        return new ChunkCoordinate(dimension, input.readInt(), input.readInt());
    }

    public static void writeRegion(DataOutput output, RegionCoordinate region) throws IOException {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(region, "region");

        output.writeByte(FORMAT_VERSION);
        writeDimension(output, region.dimension());
        output.writeInt(region.x());
        output.writeInt(region.z());
    }

    public static RegionCoordinate readRegion(DataInput input) throws IOException {
        Objects.requireNonNull(input, "input");
        requireSupportedVersion(input);

        Identifier dimension = readDimension(input);
        return new RegionCoordinate(dimension, input.readInt(), input.readInt());
    }

    private static void requireSupportedVersion(DataInput input) throws IOException {
        int version = input.readUnsignedByte();
        if (version != FORMAT_VERSION) {
            throw new IOException("Unsupported coordinate encoding version: " + version);
        }
    }

    private static void writeDimension(DataOutput output, Identifier dimension) throws IOException {
        byte[] bytes = dimension.toString().getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0 || bytes.length > MAX_DIMENSION_ID_BYTES) {
            throw new IOException("Dimension identifier exceeds the encoding limit");
        }

        output.writeShort(bytes.length);
        output.write(bytes);
    }

    private static Identifier readDimension(DataInput input) throws IOException {
        int length = input.readUnsignedShort();
        if (length == 0 || length > MAX_DIMENSION_ID_BYTES) {
            throw new IOException("Invalid dimension identifier length: " + length);
        }

        byte[] bytes = new byte[length];
        input.readFully(bytes);
        String encoded;
        try {
            encoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException exception) {
            throw new IOException("Dimension identifier is not valid UTF-8", exception);
        }

        try {
            Identifier dimension = Identifier.parse(encoded);
            if (!dimension.toString().equals(encoded)) {
                throw new IOException("Dimension identifier is not canonical: " + encoded);
            }
            return dimension;
        } catch (IdentifierException | IllegalArgumentException exception) {
            throw new IOException("Invalid dimension identifier: " + encoded, exception);
        }
    }
}
