package io.github.gt_ayush.farhorizon.network;

import io.github.gt_ayush.farhorizon.protocol.HorizonCapabilities;
import io.github.gt_ayush.farhorizon.protocol.HorizonHandshake;
import io.github.gt_ayush.farhorizon.protocol.ProtocolVersion;
import io.netty.buffer.Unpooled;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HorizonHandshakeClient {
    private static final Logger LOGGER = LoggerFactory.getLogger("farhorizon");

    private HorizonHandshakeClient() {
    }

    public static void register() {
        ClientLoginConnectionEvents.QUERY_START.register((listener, client) -> {
            ClientLoginNetworking.registerReceiver(
                    HorizonHandshakeServer.SERVER_OFFER,
                    (receivingClient, receivingListener, serverOffer, callbacksConsumer) ->
                            handleServerOffer(serverOffer));
        });
    }

    private static CompletableFuture<FriendlyByteBuf> handleServerOffer(
            FriendlyByteBuf serverPayload) {
        try {
            HorizonHandshake.ServerOffer serverOffer =
                    HorizonHandshake.readServerOffer(serverPayload);
            if (!serverOffer.horizonEnabled()) {
                LOGGER.info("FarHorizon server disabled horizon support");
                return CompletableFuture.completedFuture(null);
            }

            HorizonHandshake.ClientOffer clientOffer = new HorizonHandshake.ClientOffer(
                    ProtocolVersion.CURRENT,
                    Set.of(
                            HorizonCapabilities.REGISTRY_MANIFEST,
                            HorizonCapabilities.HEIGHT_SAMPLE,
                            HorizonCapabilities.INTEREST_SUBSCRIPTION,
                            HorizonCapabilities.DELTA_STREAM),
                    Set.of(HorizonCapabilities.REGISTRY_MANIFEST));

            FriendlyByteBuf response = new FriendlyByteBuf(Unpooled.buffer());
            HorizonHandshake.writeClientOffer(response, clientOffer);
            LOGGER.info("Sending FarHorizon login offer with protocol {}",
                    clientOffer.protocol());
            return CompletableFuture.completedFuture(response);
        } catch (RuntimeException exception) {
            LOGGER.warn("Could not process the FarHorizon login offer", exception);
            return CompletableFuture.completedFuture(null);
        }
    }
}
