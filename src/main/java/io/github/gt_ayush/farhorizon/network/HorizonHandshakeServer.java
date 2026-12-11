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
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HorizonHandshakeServer {
    public static final Identifier SERVER_OFFER =
            Identifier.parse("farhorizon:login/server_offer");

    private static final Logger LOGGER = LoggerFactory.getLogger("farhorizon");
    private static final HorizonSessionManager SESSIONS = new HorizonSessionManager();

    private HorizonHandshakeServer() {
    }

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(
                ClientContextPayload.TYPE, ClientContextPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                ServerContextPayload.TYPE, ServerContextPayload.CODEC);
        if (!ServerPlayNetworking.registerGlobalReceiver(
                ClientContextPayload.TYPE,
                HorizonHandshakeServer::handleClientContext)) {
            throw new IllegalStateException("FarHorizon client-context receiver is already registered");
        }
        LOGGER.info("Registered FarHorizon client-context receiver");
        ServerLoginConnectionEvents.QUERY_START.register(
                (listener, server, sender, synchronizer) ->
                        startHandshake(listener, server, sender, synchronizer));
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> SESSIONS.remove(handler.getPlayer().getGameProfile().name()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SESSIONS.clear());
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
        SESSIONS.remove(listener.getUserName());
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
                SERVER_OFFER,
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
            SESSIONS.remove(listener.getUserName());
            return;
        }
        if (!understood) {
            LOGGER.debug("Client did not understand the Horizon login offer; allowing vanilla login");
            SESSIONS.remove(listener.getUserName());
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

            SESSIONS.store(listener.getUserName(), new HorizonSession(
                    negotiated,
                    serverOffer,
                    clientOffer,
                    serverOffer.dimensions(),
                    null,
                    false));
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

    private static void handleClientContext(
            ClientContextPayload payload,
            ServerPlayNetworking.Context context) {
        String playerName = context.player().getGameProfile().name();
        HorizonSession session = SESSIONS.get(playerName).orElse(null);
        if (session == null) {
            LOGGER.warn("Rejecting FarHorizon client context without a negotiated session for {}",
                    playerName);
            context.player().connection.disconnect(Component.literal(
                    "FarHorizon session negotiation was not completed."));
            return;
        }

        String currentRegistryFingerprint =
                ServerRegistryCompatibility.manifestFor(context.server()).fingerprint();
        Identifier playerDimension = context.player().level().dimension().identifier();
        try {
            HorizonHandshake.requireCompatibleContext(
                    session.serverOffer(),
                    payload.registryFingerprint(),
                    payload.dimension(),
                    playerDimension);
        } catch (HorizonHandshake.IncompatibleContextException exception) {
            LOGGER.warn("Rejecting Horizon session for {}: {}", playerName, exception.getMessage());
            context.player().connection.disconnect(Component.literal(
                    "FarHorizon compatibility check failed: " + exception.getMessage()));
            SESSIONS.remove(playerName);
            return;
        }
        if (!currentRegistryFingerprint.equals(session.serverOffer().registryFingerprint())) {
            LOGGER.error("Server registry manifest changed during Horizon login for {}", playerName);
            context.player().connection.disconnect(Component.literal(
                    "FarHorizon server registry changed during login."));
            SESSIONS.remove(playerName);
            return;
        }

        HorizonSession verifiedSession =
                SESSIONS.confirmDimension(playerName, payload.dimension()).orElse(null);
        if (verifiedSession == null || !verifiedSession.contextVerified()) {
            LOGGER.error("Could not finalize Horizon session context for {}", playerName);
            context.player().connection.disconnect(Component.literal(
                    "FarHorizon could not finalize session compatibility."));
            SESSIONS.remove(playerName);
            return;
        }
        ServerPlayNetworking.send(context.player(), new ServerContextPayload(payload.dimension()));
        LOGGER.info("Verified FarHorizon session for {} in {} with registry fingerprint {}",
                playerName, payload.dimension(), payload.registryFingerprint());
    }
}
