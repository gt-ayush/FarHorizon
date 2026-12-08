package io.github.gt_ayush.farhorizon.protocol;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class GenerationCompatibility {
    private GenerationCompatibility() {
    }

    public static void requireCompatible(GenerationInputs local, GenerationInputs remote)
            throws IncompatibleGenerationException {
        Objects.requireNonNull(local, "local");
        Objects.requireNonNull(remote, "remote");

        List<String> differences = new ArrayList<>();
        if (!local.dimension().equals(remote.dimension())) {
            differences.add("dimension");
        }
        if (!local.seedFingerprint().equals(remote.seedFingerprint())) {
            differences.add("seed");
        }
        if (!local.registryFingerprint().equals(remote.registryFingerprint())) {
            differences.add("registry");
        }
        if (!local.generatorSettingsFingerprint().equals(remote.generatorSettingsFingerprint())) {
            differences.add("generator settings");
        }
        if (!differences.isEmpty()) {
            throw new IncompatibleGenerationException(differences);
        }
    }

    public static final class IncompatibleGenerationException extends Exception {
        private final List<String> differences;

        public IncompatibleGenerationException(List<String> differences) {
            super("Generation inputs differ: " + String.join(", ", differences));
            this.differences = List.copyOf(differences);
        }

        public List<String> differences() {
            return differences;
        }
    }
}
