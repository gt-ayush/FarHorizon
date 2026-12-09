package io.github.gt_ayush.farhorizon;

import io.github.gt_ayush.farhorizon.terrain.TerrainMeshRenderer;
import io.github.gt_ayush.farhorizon.terrain.TerrainSamplingCommand;
import io.github.gt_ayush.farhorizon.network.HorizonHandshakeClient;
import net.fabricmc.api.ClientModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class FarHorizonClient implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger(FarHorizon.MOD_ID);

    @Override
    public void onInitializeClient() {
        TerrainMeshRenderer.register();
        TerrainSamplingCommand.register();
        HorizonHandshakeClient.register();
        LOGGER.info("FarHorizon client initialized; base-height mesh preview is available.");
    }
}
