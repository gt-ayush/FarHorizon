package io.github.gt_ayush.farhorizon.protocol;

import java.util.Objects;
import net.minecraft.resources.Identifier;

public record GenerationInputs(
        Identifier dimension,
        String seedFingerprint,
        String registryFingerprint,
        String generatorSettingsFingerprint) {
    public GenerationInputs {
        Objects.requireNonNull(dimension, "dimension");
        requireSha256Fingerprint(seedFingerprint, "seedFingerprint");
        requireSha256Fingerprint(registryFingerprint, "registryFingerprint");
        requireSha256Fingerprint(generatorSettingsFingerprint, "generatorSettingsFingerprint");
    }

    private static void requireSha256Fingerprint(String value, String fieldName) {
        Objects.requireNonNull(value, fieldName);
        if (value.length() != 64) {
            throw new IllegalArgumentException(fieldName + " must be a lowercase SHA-256 fingerprint");
        }
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (!((character >= '0' && character <= '9') || (character >= 'a' && character <= 'f'))) {
                throw new IllegalArgumentException(fieldName + " must be a lowercase SHA-256 fingerprint");
            }
        }
    }
}
