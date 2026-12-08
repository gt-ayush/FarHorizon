package io.github.gt_ayush.farhorizon.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class GenerationCompatibilityTest {
    private static final GenerationInputs BASE = new GenerationInputs(
            id("minecraft:overworld"), fingerprint('a'), fingerprint('b'), fingerprint('c'));

    @Test
    void acceptsIdenticalGenerationInputs() throws Exception {
        GenerationCompatibility.requireCompatible(BASE, BASE);
    }

    @Test
    void rejectsDifferencesInEveryGenerationInput() {
        List<GenerationInputs> incompatibleInputs = List.of(
                new GenerationInputs(id("minecraft:the_nether"),
                        fingerprint('a'), fingerprint('b'), fingerprint('c')),
                new GenerationInputs(id("minecraft:overworld"),
                        fingerprint('d'), fingerprint('b'), fingerprint('c')),
                new GenerationInputs(id("minecraft:overworld"),
                        fingerprint('a'), fingerprint('d'), fingerprint('c')),
                new GenerationInputs(id("minecraft:overworld"),
                        fingerprint('a'), fingerprint('b'), fingerprint('d')));

        for (GenerationInputs remote : incompatibleInputs) {
            assertThrows(GenerationCompatibility.IncompatibleGenerationException.class,
                    () -> GenerationCompatibility.requireCompatible(BASE, remote));
        }
    }

    @Test
    void mismatchDiagnosticsNameInputsWithoutIncludingFingerprints() {
        GenerationInputs remote = new GenerationInputs(
                id("minecraft:overworld"), fingerprint('d'), fingerprint('b'), fingerprint('c'));

        GenerationCompatibility.IncompatibleGenerationException exception = assertThrows(
                GenerationCompatibility.IncompatibleGenerationException.class,
                () -> GenerationCompatibility.requireCompatible(BASE, remote));

        assertEquals(List.of("seed"), exception.differences());
        assertFalse(exception.getMessage().contains(fingerprint('a')));
    }

    @Test
    void fingerprintsMustBeCanonicalSha256Hex() {
        assertThrows(IllegalArgumentException.class,
                () -> new GenerationInputs(id("minecraft:overworld"),
                        "A".repeat(64), fingerprint('b'), fingerprint('c')));
    }

    private static String fingerprint(char character) {
        return String.valueOf(character).repeat(64);
    }

    private static Identifier id(String value) {
        return Identifier.parse(value);
    }
}
