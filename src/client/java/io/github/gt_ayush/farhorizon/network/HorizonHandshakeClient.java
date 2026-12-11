package io.github.gt_ayush.farhorizon.network;

import io.github.gt_ayush.farhorizon.protocol.HorizonCapabilities;
import io.github.gt_ayush.farhorizon.protocol.HorizonHandshake;
import io.github.gt_ayush.farhorizon.protocol.ProtocolNegotiator;
import io.github.gt_ayush.farhorizon.protocol.ProtocolVersion;
import io.github.gt_ayush.farhorizon.registry.RegistryManifest;
import io.netty.buffer.Unpooled;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HorizonHandshakeClient {
    private static final Logger LOGGER = LoggerFactory.getLogger("farhorizon");
    private static volatile ClientSession activeSession;

    private HorizonHandshakeClient() {
    }

    public static void register() {
        ClientLoginConnectionEvents.QUERY_START.register((listener, client) -> {
            ClientLoginNetworking.registerReceiver(
                    HorizonHandshakeServer.SERVER_OFFER,
                    (receivingClient, receivingListener, serverOffer, callbacksConsumer) ->
                            handleServerOffer(serverOffer));
        });
        ClientPlayConnectionEvents.JOIN.register(
                (handler, sender, client) -> confirmClientContext(client));
        ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> activeSession = null);
        ClientPlayNetworking.registerGlobalReceiver(
                ServerContextPayload.TYPE,
                (payload, context) -> acceptServerContext(payload));
    }

    private static CompletableFuture<FriendlyByteBuf> handleServerOffer(
            FriendlyByteBuf serverPayload) {
        try {
            HorizonHandshake.ServerOffer serverOffer =
                    HorizonHandshake.readServerOffer(serverPayload);
            if (!serverOffer.horizonEnabled()) {
                activeSession = null;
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
            try {
                ProtocolNegotiator.NegotiatedProtocol negotiated =
                        ProtocolNegotiator.negotiate(
                            new ProtocolNegotiator.Offer(
                                    serverOffer.protocol(),
                                    serverOffer.supportedCapabilities(),
                                    serverOffer.requiredCapabilities()),
                            new ProtocolNegotiator.Offer(
                                    clientOffer.protocol(),
                                    clientOffer.supportedCapabilities(),
                                    clientOffer.requiredCapabilities()));
                activeSession = new ClientSession(
                        serverOffer, clientOffer, negotiated, null, null, false);
            } catch (ProtocolNegotiator.IncompatibleProtocolException exception) {
                activeSession = null;
                LOGGER.warn("Local protocol negotiation failed; sending the offer for server rejection",
                        exception);
            }
            LOGGER.info("Sending FarHorizon login offer with protocol {}",
                    clientOffer.protocol());
            return CompletableFuture.completedFuture(response);
        } catch (RuntimeException exception) {
            LOGGER.warn("Could not process the FarHorizon login offer", exception);
            return CompletableFuture.completedFuture(null);
        }
    }

    private static void confirmClientContext(Minecraft client) {
        ClientSession session = activeSession;
        if (session == null || client.level == null) {
            return;
        }

        String registryFingerprint =
                RegistryManifest.capture(client.level.registryAccess()).fingerprint();
        Identifier activeDimension = client.level.dimension().identifier();
        if (!ClientPlayNetworking.canSend(ClientContextPayload.TYPE)) {
            LOGGER.error("Server did not register the FarHorizon context confirmation channel");
            return;
        }

        ClientPlayNetworking.send(new ClientContextPayload(registryFingerprint, activeDimension));
        activeSession = new ClientSession(
                session.serverOffer(),
                session.clientOffer(),
                session.negotiated(),
                registryFingerprint,
                activeDimension,
                false);
        LOGGER.info("Sent FarHorizon registry and dimension context for {}",
                activeDimension);
    }

    private static void acceptServerContext(ServerContextPayload payload) {
        ClientSession session = activeSession;
        if (session == null || session.localRegistryFingerprint() == null) {
            LOGGER.warn("Received FarHorizon context confirmation without a pending client context");
            return;
        }
        if (!session.serverOffer().dimensions().contains(payload.activeDimension())
                || !payload.activeDimension().equals(session.activeDimension())) {
            LOGGER.error("Server returned an unexpected FarHorizon active dimension {}",
                    payload.activeDimension());
            activeSession = null;
            return;
        }
        activeSession = new ClientSession(
                session.serverOffer(),
                session.clientOffer(),
                session.negotiated(),
                session.localRegistryFingerprint(),
                payload.activeDimension(),
                true);
        LOGGER.info("FarHorizon session verified for dimension {} using protocol {}",
                payload.activeDimension(),
                session.negotiated().version());
    }

    public static Optional<ClientSession> session() {
        return Optional.ofNullable(activeSession);
    }

    public record ClientSession(
            HorizonHandshake.ServerOffer serverOffer,
            HorizonHandshake.ClientOffer clientOffer,
            ProtocolNegotiator.NegotiatedProtocol negotiated,
            String localRegistryFingerprint,
            Identifier activeDimension,
            boolean contextVerified) {
    }
}
