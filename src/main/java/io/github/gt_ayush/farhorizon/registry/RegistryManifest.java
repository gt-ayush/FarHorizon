package io.github.gt_ayush.farhorizon.registry;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

public final class RegistryManifest {
    public static final int FORMAT_VERSION = 1;

    private static final String HASH_DOMAIN = "farhorizon:registry-manifest";
    private static final Comparator<Identifier> IDENTIFIER_ORDER =
            Comparator.comparing(Identifier::toString);

    private final List<RegistrySnapshot> registries;
    private final String fingerprint;

    private RegistryManifest(List<RegistrySnapshot> registries) {
        this.registries = List.copyOf(registries);
        this.fingerprint = fingerprintOf(this.registries);
    }

    public static RegistryManifest capture(RegistryAccess dynamicRegistries) {
        Objects.requireNonNull(dynamicRegistries, "dynamicRegistries");

        Map<Identifier, Set<Identifier>> entriesByRegistry = new HashMap<>();
        BuiltInRegistries.REGISTRY.stream()
                .forEach(registry -> addRegistry(entriesByRegistry, registry));
        dynamicRegistries.registries()
                .forEach(entry -> addRegistry(entriesByRegistry, entry.value()));

        return fromEntries(entriesByRegistry);
    }

    public static RegistryManifest fromEntries(
            Map<Identifier, ? extends Collection<Identifier>> entriesByRegistry) {
        Objects.requireNonNull(entriesByRegistry, "entriesByRegistry");
        if (entriesByRegistry.isEmpty()) {
            throw new IllegalArgumentException("A registry manifest must contain at least one registry");
        }

        List<RegistrySnapshot> snapshots = new ArrayList<>(entriesByRegistry.size());
        entriesByRegistry.forEach((registryId, entryIds) -> {
            Objects.requireNonNull(entryIds, "entryIds");
            snapshots.add(new RegistrySnapshot(registryId, new ArrayList<>(entryIds)));
        });
        snapshots.sort(Comparator.comparing(snapshot -> snapshot.registryId().toString()));

        return new RegistryManifest(snapshots);
    }

    public List<RegistrySnapshot> registries() {
        return registries;
    }

    public String fingerprint() {
        return fingerprint;
    }

    public boolean hasSameMembership(RegistryManifest other) {
        Objects.requireNonNull(other, "other");
        return fingerprint.equals(other.fingerprint);
    }

    private static void addRegistry(
            Map<Identifier, Set<Identifier>> entriesByRegistry,
            Registry<?> registry) {
        Identifier registryId = registry.key().identifier();
        Set<Identifier> entryIds = entriesByRegistry.computeIfAbsent(registryId, ignored -> new HashSet<>());
        entryIds.addAll(registry.keySet());
    }

    private static String fingerprintOf(List<RegistrySnapshot> snapshots) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, HASH_DOMAIN);
            updateInt(digest, FORMAT_VERSION);
            updateInt(digest, snapshots.size());

            for (RegistrySnapshot snapshot : snapshots) {
                updateString(digest, snapshot.registryId().toString());
                updateInt(digest, snapshot.entryIds().size());
                for (Identifier entryId : snapshot.entryIds()) {
                    updateString(digest, entryId.toString());
                }
            }

            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("The Java runtime does not provide SHA-256", exception);
        }
    }

    private static void updateString(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        updateInt(digest, bytes.length);
        digest.update(bytes);
    }

    private static void updateInt(MessageDigest digest, int value) {
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(value).array());
    }

    public record RegistrySnapshot(Identifier registryId, List<Identifier> entryIds) {
        public RegistrySnapshot {
            Objects.requireNonNull(registryId, "registryId");
            Objects.requireNonNull(entryIds, "entryIds");

            List<Identifier> sortedEntryIds = new ArrayList<>(entryIds.size());
            Set<Identifier> uniqueEntryIds = new HashSet<>();
            for (Identifier entryId : entryIds) {
                Objects.requireNonNull(entryId, "entryId");
                if (!uniqueEntryIds.add(entryId)) {
                    throw new IllegalArgumentException(
                            "Duplicate entry " + entryId + " in registry " + registryId);
                }
                sortedEntryIds.add(entryId);
            }
            sortedEntryIds.sort(IDENTIFIER_ORDER);
            entryIds = List.copyOf(sortedEntryIds);
        }
    }
}
