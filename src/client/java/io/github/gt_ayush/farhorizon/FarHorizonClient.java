package io.github.gt_ayush.farhorizon;

import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FarHorizonClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger(FarHorizon.MOD_ID);

    @Override
    public void onInitializeClient() {
        LOGGER.info("FarHorizon client initialized; rendering features are not implemented yet.");
    }
}
