package io.github.gt_ayush.farhorizon;

import io.github.gt_ayush.farhorizon.registry.ServerRegistryCompatibility;
import io.github.gt_ayush.farhorizon.network.HorizonHandshakeServer;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FarHorizon implements ModInitializer {
    public static final String MOD_ID = "farhorizon";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        ServerRegistryCompatibility.register();
        HorizonHandshakeServer.register();
        LOGGER.info("FarHorizon initialized; horizon features are not implemented yet.");
    }
}
