package io.github.gt_ayush.farhorizon.cache;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.gt_ayush.farhorizon.coordinate.RegionCoordinate;
import io.github.gt_ayush.farhorizon.protocol.CacheSchema;
import io.github.gt_ayush.farhorizon.protocol.GenerationInputs;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class PackedRegionRecordTest {
    private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld");
    private static final RegionCacheKey KEY = new RegionCacheKey(
            new GenerationInputs(OVERWORLD, fingerprint('a'), fingerprint('b'), fingerprint('c')),
            new RegionCoordinate(OVERWORLD, 0, 0),
            0,
            fingerprint('e'));

    @Test
    void payloadIsDefensivelyCopied() {
        byte[] source = {1, 2, 3};
        PackedRegionRecord record = new PackedRegionRecord(CacheSchema.CURRENT_VERSION, KEY, source);
        source[0] = 9;
        byte[] returnedPayload = record.packedPayload();
        returnedPayload[1] = 9;

        assertArrayEquals(new byte[] {1, 2, 3}, record.packedPayload());
    }

    @Test
    void rejectsUnsupportedSchemaAndEmptyPayload() {
        assertThrows(IllegalArgumentException.class,
                () -> new PackedRegionRecord(0, KEY, new byte[] {1}));
        assertThrows(IllegalArgumentException.class,
                () -> new PackedRegionRecord(CacheSchema.CURRENT_VERSION + 1, KEY, new byte[] {1}));
        assertThrows(IllegalArgumentException.class,
                () -> new PackedRegionRecord(CacheSchema.CURRENT_VERSION, KEY, new byte[0]));
    }

    @Test
    void exposesCurrentSchemaAndCacheIdentity() {
        PackedRegionRecord record = new PackedRegionRecord(CacheSchema.CURRENT_VERSION, KEY, new byte[] {1});

        assertEquals(CacheSchema.CURRENT_VERSION, record.schemaVersion());
        assertEquals(KEY, record.key());
    }

    private static String fingerprint(char character) {
        return String.valueOf(character).repeat(64);
    }
}
