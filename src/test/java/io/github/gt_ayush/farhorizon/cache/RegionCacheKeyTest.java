package io.github.gt_ayush.farhorizon.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.gt_ayush.farhorizon.coordinate.RegionCoordinate;
import io.github.gt_ayush.farhorizon.protocol.GenerationInputs;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class RegionCacheKeyTest {
    private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld");
    private static final Identifier NETHER = Identifier.parse("minecraft:the_nether");
    private static final GenerationInputs INPUTS =
            new GenerationInputs(OVERWORLD, fingerprint('a'), fingerprint('b'), fingerprint('c'));
    private static final String PROFILE = fingerprint('e');

    @Test
    void fingerprintIsDeterministicAndIncludesEveryGenerationIdentity() {
        RegionCacheKey base = key(INPUTS, new RegionCoordinate(OVERWORLD, -2, 4), 3);

        assertEquals(base.fingerprint(), key(INPUTS, new RegionCoordinate(OVERWORLD, -2, 4), 3).fingerprint());
        assertNotEquals(base.fingerprint(), key(
                new GenerationInputs(NETHER, fingerprint('a'), fingerprint('b'), fingerprint('c')),
                new RegionCoordinate(NETHER, -2, 4), 3).fingerprint());
        assertNotEquals(base.fingerprint(), key(
                new GenerationInputs(OVERWORLD, fingerprint('d'), fingerprint('b'), fingerprint('c')),
                base.region(), 3).fingerprint());
        assertNotEquals(base.fingerprint(), key(
                new GenerationInputs(OVERWORLD, fingerprint('a'), fingerprint('d'), fingerprint('c')),
                base.region(), 3).fingerprint());
        assertNotEquals(base.fingerprint(), key(
                new GenerationInputs(OVERWORLD, fingerprint('a'), fingerprint('b'), fingerprint('d')),
                base.region(), 3).fingerprint());
        assertNotEquals(base.fingerprint(), key(INPUTS, new RegionCoordinate(OVERWORLD, -1, 4), 3).fingerprint());
        assertNotEquals(base.fingerprint(), key(INPUTS, base.region(), 4).fingerprint());
        assertNotEquals(base.fingerprint(), new RegionCacheKey(
                INPUTS, base.region(), 3, fingerprint('f')).fingerprint());
    }

    @Test
    void keyRejectsDifferentDimensionsAndNegativeLod() {
        assertThrows(IllegalArgumentException.class,
                () -> key(INPUTS, new RegionCoordinate(NETHER, 0, 0), 0));
        assertThrows(IllegalArgumentException.class,
                () -> key(INPUTS, new RegionCoordinate(OVERWORLD, 0, 0), -1));
    }

    private static RegionCacheKey key(GenerationInputs inputs, RegionCoordinate region, int lodLevel) {
        return new RegionCacheKey(inputs, region, lodLevel, PROFILE);
    }

    private static String fingerprint(char character) {
        return String.valueOf(character).repeat(64);
    }
}
