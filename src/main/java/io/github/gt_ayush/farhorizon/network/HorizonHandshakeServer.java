package io.github.gt_ayush.farhorizon.network;

import io.github.gt_ayush.farhorizon.protocol.HorizonCapabilities;
import io.github.gt_ayush.farhorizon.protocol.HorizonHandshake;
import io.github.gt_ayush.farhorizon.protocol.HorizonSession;
import io.github.gt_ayush.farhorizon.protocol.HorizonSessionManager;
import io.github.gt_ayush.farhorizon.protocol.ProtocolNegotiator;
import io.github.gt_ayush.farhorizon.protocol.ProtocolVersion;
import io.github.gt_ayush.farhorizon.registry.ServerRegistryCompatibility;
import io.netty.buffer.Unpooled;
import java.util.Set;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HorizonHandshakeServer {
    public static final Identifier SERVER_OFFER =
            Identifier.parse("farhorizon:login/server_offer");
    public static final Identifier CLIENT_OFFER =
            Identifier.parse("farhorizon:login/client_offer");

    private static final Logger LOGGER = LoggerFactory.getLogger("farhorizon");
    private static final HorizonSessionManager SESSIONS = new HorizonSessionManager();

    private HorizonHandshakeServer() {
    }

    public static void register() {
        ServerLoginConnectionEvents.QUERY_START.register(
                (listener, server, sender, synchronizer) ->
                        startHandshake(listener, server, sender, synchronizer));
        ServerLoginConnectionEvents.DISCONNECT.register(
                (listener, server) -> SESSIONS.remove(listener));
    }

    public static HorizonSessionManager sessions() {
        return SESSIONS;
    }

    private static void startHandshake(
            net.minecraft.server.network.ServerLoginPacketListenerImpl listener,
            MinecraftServer server,
            net.fabricmc.fabric.api.networking.v1.LoginPacketSender sender,
            ServerLoginNetworking.LoginSynchronizer synchronizer) {
        boolean enabled = Boolean.parseBoolean(
                System.getProperty("farhorizon.enabled", "true"));
        Set<Identifier> dimensions = server.levelKeys().stream()
                .map(resourceKey -> resourceKey.identifier())
                .collect(Collectors.toUnmodifiableSet());
        String fingerprint = ServerRegistryCompatibility.manifestFor(server).fingerprint();
        Set<Identifier> supported = HorizonHandshake.standardServerCapabilities(enabled);
        Set<Identifier> required = enabled
                ? Set.of(HorizonCapabilities.REGISTRY_MANIFEST)
                : Set.of();

        HorizonHandshake.ServerOffer offer = new HorizonHandshake.ServerOffer(
                ProtocolVersion.CURRENT,
                fingerprint,
                supported,
                required,
                dimensions,
                enabled);

        ServerLoginNetworking.registerReceiver(
                listener,
                CLIENT_OFFER,
                (respondingServer, respondingListener, understood, response, responseSynchronizer,
                        responseSender) -> handleResponse(
                                respondingServer,
                                respondingListener,
                                understood,
                                response,
                                responseSynchronizer,
                                offer));

        FriendlyByteBuf offerPayload = new FriendlyByteBuf(Unpooled.buffer());
        HorizonHandshake.writeServerOffer(offerPayload, offer);
        sender.sendPacket(SERVER_OFFER, offerPayload);
    }

    private static void handleResponse(
            MinecraftServer server,
            net.minecraft.server.network.ServerLoginPacketListenerImpl listener,
            boolean understood,
            FriendlyByteBuf response,
            ServerLoginNetworking.LoginSynchronizer synchronizer,
            HorizonHandshake.ServerOffer serverOffer) {
        if (!serverOffer.horizonEnabled()) {
            LOGGER.info("Horizon handshake disabled; accepting login without horizon support");
            SESSIONS.remove(listener);
            return;
        }
        if (!understood) {
            LOGGER.debug("Client did not understand the Horizon login offer; allowing vanilla login");
            SESSIONS.remove(listener);
            return;
        }

        try {
            HorizonHandshake.ClientOffer clientOffer =
                    HorizonHandshake.readClientOffer(response);
            ProtocolNegotiator.Offer serverNegotiationOffer = new ProtocolNegotiator.Offer(
                    serverOffer.protocol(),
                    serverOffer.supportedCapabilities(),
                    serverOffer.requiredCapabilities());
            ProtocolNegotiator.Offer clientNegotiationOffer = new ProtocolNegotiator.Offer(
                    clientOffer.protocol(),
                    clientOffer.supportedCapabilities(),
                    clientOffer.requiredCapabilities());
            ProtocolNegotiator.NegotiatedProtocol negotiated =
                    ProtocolNegotiator.negotiate(
                            serverNegotiationOffer,
                            clientNegotiationOffer);

            SESSIONS.store(listener, new HorizonSession(
                    negotiated,
                    serverOffer,
                    clientOffer,
                    serverOffer.dimensions()));
            LOGGER.info("Negotiated Horizon protocol {} with capabilities {}",
                    negotiated.version(),
                    negotiated.capabilities());
        } catch (ProtocolNegotiator.IncompatibleProtocolException
                 | RuntimeException exception) {
            LOGGER.warn("Rejecting incompatible Horizon login: {}", exception.getMessage());
            listener.disconnect(Component.literal(
                    "FarHorizon login compatibility check failed: " + exception.getMessage()));
        }
    }
}
