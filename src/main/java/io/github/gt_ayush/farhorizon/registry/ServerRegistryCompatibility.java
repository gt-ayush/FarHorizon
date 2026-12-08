package io.github.gt_ayush.farhorizon.registry;

import java.util.Objects;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ServerRegistryCompatibility {
    private static final Logger LOGGER = LoggerFactory.getLogger("farhorizon");

    private static volatile ActiveServer activeServer;

    private ServerRegistryCompatibility() {
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(ServerRegistryCompatibility::capture);
        ServerLifecycleEvents.SERVER_STOPPED.register(ServerRegistryCompatibility::clear);
    }

    public static RegistryManifest manifestFor(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        ActiveServer active = activeServer;
        if (active == null || active.server() != server) {
            throw new IllegalStateException("Registry manifest is unavailable for this server");
        }
        return active.manifest();
    }

    public static void requireCompatible(MinecraftServer server, RegistryManifest peerManifest)
            throws IncompatibleRegistryException {
        Objects.requireNonNull(peerManifest, "peerManifest");
        RegistryManifest localManifest = manifestFor(server);
        if (!localManifest.hasSameMembership(peerManifest)) {
            throw new IncompatibleRegistryException(
                    "Registry membership differs between server and peer");
        }
    }

    private static void capture(MinecraftServer server) {
        RegistryAccess registryAccess = server.registryAccess();
        RegistryManifest manifest = RegistryManifest.capture(registryAccess);
        activeServer = new ActiveServer(server, manifest);
        LOGGER.info("Captured registry compatibility manifest with {} registries",
                manifest.registries().size());
    }

    private static void clear(MinecraftServer server) {
        ActiveServer active = activeServer;
        if (active != null && active.server() == server) {
            activeServer = null;
        }
    }

    private record ActiveServer(MinecraftServer server, RegistryManifest manifest) {
    }

    public static final class IncompatibleRegistryException extends Exception {
        public IncompatibleRegistryException(String message) {
            super(message);
        }
    }
}
