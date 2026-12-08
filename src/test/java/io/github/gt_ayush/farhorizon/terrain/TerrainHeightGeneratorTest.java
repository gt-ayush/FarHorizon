package io.github.gt_ayush.farhorizon.terrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class TerrainHeightGeneratorTest {
    private static final Identifier OVERWORLD = Identifier.parse("minecraft:overworld");

    @Test
    void repeatedSamplingProducesEquivalentBoundedGrids() {
        TerrainHeightGrid first = TerrainHeightGenerator.generate(
                OVERWORLD, -12, 20, 4, 3, 8, TerrainHeightGeneratorTest::sampleHeight);
        TerrainHeightGrid second = TerrainHeightGenerator.generate(
                OVERWORLD, -12, 20, 4, 3, 8, TerrainHeightGeneratorTest::sampleHeight);

        assertEquals(first, second);
        assertEquals(first.fingerprint(), second.fingerprint());
        assertEquals(12, first.heights().size());
        assertEquals(sampleHeight(-12, 20), first.heightAt(0, 0));
        assertEquals(sampleHeight(12, 36), first.heightAt(3, 2));
        TerrainHeightGrid different = TerrainHeightGenerator.generate(
                OVERWORLD, -12, 20, 4, 3, 8, (x, z) -> sampleHeight(x, z) + 1);
        assertNotEquals(first.fingerprint(), different.fingerprint());
    }

    @Test
    void invalidOrOversizedRequestsFailBeforeSampling() {
        AtomicInteger sampleCalls = new AtomicInteger();

        assertThrows(IllegalArgumentException.class, () -> TerrainHeightGenerator.generate(
                OVERWORLD, 0, 0, 9, 8, 1, (x, z) -> sampleCalls.incrementAndGet()));
        assertThrows(IllegalArgumentException.class, () -> TerrainHeightGenerator.generate(
                OVERWORLD, 0, 0, 2, 2, 0, (x, z) -> sampleCalls.incrementAndGet()));
        assertEquals(0, sampleCalls.get());
    }

    @Test
    void rejectsCoordinateOverflowAndOutOfBoundsReads() {
        assertThrows(ArithmeticException.class, () -> TerrainHeightGenerator.generate(
                OVERWORLD, Integer.MAX_VALUE - 1, 0, 2, 1, 2, (x, z) -> 0));

        TerrainHeightGrid grid = TerrainHeightGenerator.generate(
                OVERWORLD, 0, 0, 1, 1, 1, (x, z) -> 64);
        assertThrows(IndexOutOfBoundsException.class, () -> grid.heightAt(1, 0));
    }

    private static int sampleHeight(int x, int z) {
        return Math.floorMod(31 * x + z, 256);
    }
}
