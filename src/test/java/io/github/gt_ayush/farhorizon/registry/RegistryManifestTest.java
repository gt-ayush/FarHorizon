package io.github.gt_ayush.farhorizon.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RegistryManifestTest {
    @BeforeAll
    static void bootstrapMinecraftRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void registrationOrderDoesNotChangeManifest() {
        Map<Identifier, Collection<Identifier>> first = new LinkedHashMap<>();
        first.put(id("minecraft:biome"), List.of(id("minecraft:plains"), id("minecraft:forest")));
        first.put(id("minecraft:block"), List.of(id("minecraft:stone"), id("minecraft:dirt")));

        Map<Identifier, Collection<Identifier>> reversed = new LinkedHashMap<>();
        reversed.put(id("minecraft:block"), List.of(id("minecraft:dirt"), id("minecraft:stone")));
        reversed.put(id("minecraft:biome"), List.of(id("minecraft:forest"), id("minecraft:plains")));

        RegistryManifest firstManifest = RegistryManifest.fromEntries(first);
        RegistryManifest reversedManifest = RegistryManifest.fromEntries(reversed);

        assertEquals(firstManifest.fingerprint(), reversedManifest.fingerprint());
        assertEquals(firstManifest.registries(), reversedManifest.registries());
    }

    @Test
    void registryMembershipChangesFingerprint() {
        RegistryManifest original = RegistryManifest.fromEntries(Map.of(
                id("minecraft:block"), List.of(id("minecraft:stone"))));
        RegistryManifest changed = RegistryManifest.fromEntries(Map.of(
                id("minecraft:block"), List.of(id("minecraft:stone"), id("example:custom_block"))));

        assertNotEquals(original.fingerprint(), changed.fingerprint());
    }

    @Test
    void moddedRegistryMembershipIsCapturedAndCompared() {
        RegistryManifest local = RegistryManifest.fromEntries(Map.of(
                id("example:worldgen/biome"),
                List.of(id("example:crystal_marsh"), id("example:blue_forest"))));
        RegistryManifest matchingPeer = RegistryManifest.fromEntries(Map.of(
                id("example:worldgen/biome"),
                List.of(id("example:blue_forest"), id("example:crystal_marsh"))));
        RegistryManifest incompatiblePeer = RegistryManifest.fromEntries(Map.of(
                id("example:worldgen/biome"),
                List.of(id("example:crystal_marsh"))));

        assertTrue(local.hasSameMembership(matchingPeer));
        assertFalse(local.hasSameMembership(incompatiblePeer));
        assertTrue(local.registries().stream().anyMatch(snapshot ->
                snapshot.registryId().equals(id("example:worldgen/biome"))
                        && snapshot.entryIds().contains(id("example:crystal_marsh"))));
    }

    @Test
    void captureIncludesBuiltinRegistryMembership() {
        RegistryManifest manifest = RegistryManifest.capture(RegistryAccess.EMPTY);

        assertTrue(manifest.registries().stream().anyMatch(snapshot ->
                snapshot.registryId().equals(Registries.BLOCK.identifier())
                        && snapshot.entryIds().contains(BuiltInRegistries.BLOCK.getKey(
                                net.minecraft.world.level.block.Blocks.STONE))));
    }

    @Test
    void duplicateEntryIdsAreRejected() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> RegistryManifest.fromEntries(Map.of(
                        id("minecraft:block"),
                        new ArrayList<>(List.of(id("minecraft:stone"), id("minecraft:stone"))))));

        assertEquals("Duplicate entry minecraft:stone in registry minecraft:block", exception.getMessage());
    }

    private static Identifier id(String value) {
        return Identifier.parse(value);
    }
}
