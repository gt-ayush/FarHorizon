package io.github.gt_ayush.farhorizon.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class HorizonHandshakeTest {
    private static final String FINGERPRINT = "a".repeat(64);

    @Test
    void serverOfferRoundTripsWithBoundedContext() {
        HorizonHandshake.ServerOffer offer = new HorizonHandshake.ServerOffer(
                ProtocolVersion.CURRENT,
                FINGERPRINT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST, HorizonCapabilities.HEIGHT_SAMPLE),
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of(Identifier.parse("minecraft:overworld"), Identifier.parse("minecraft:the_nether")),
                true);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());

        HorizonHandshake.writeServerOffer(buffer, offer);
        HorizonHandshake.ServerOffer decoded = HorizonHandshake.readServerOffer(buffer);

        assertEquals(offer, decoded);
    }

    @Test
    void clientOfferRoundTrips() {
        HorizonHandshake.ClientOffer offer = new HorizonHandshake.ClientOffer(
                ProtocolVersion.CURRENT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST, HorizonCapabilities.HEIGHT_SAMPLE),
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());

        HorizonHandshake.writeClientOffer(buffer, offer);
        HorizonHandshake.ClientOffer decoded = HorizonHandshake.readClientOffer(buffer);

        assertEquals(offer, decoded);
    }

    @Test
    void serverDisabledOfferUsesNoCapabilities() {
        Set<Identifier> capabilities = HorizonHandshake.standardServerCapabilities(false);

        assertTrue(capabilities.isEmpty());
    }

    @Test
    void clientContextRequiresMatchingRegistryAndAvailableActiveDimension() throws Exception {
        Identifier overworld = Identifier.parse("minecraft:overworld");
        HorizonHandshake.ServerOffer offer = new HorizonHandshake.ServerOffer(
                ProtocolVersion.CURRENT,
                FINGERPRINT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of(),
                Set.of(overworld),
                true);

        HorizonHandshake.requireCompatibleContext(offer, FINGERPRINT, overworld, overworld);
        assertThrows(HorizonHandshake.IncompatibleContextException.class,
                () -> HorizonHandshake.requireCompatibleContext(
                        offer, "b".repeat(64), overworld, overworld));
        assertThrows(HorizonHandshake.IncompatibleContextException.class,
                () -> HorizonHandshake.requireCompatibleContext(
                        offer, FINGERPRINT, Identifier.parse("minecraft:the_nether"), overworld));
        assertThrows(HorizonHandshake.IncompatibleContextException.class,
                () -> HorizonHandshake.requireCompatibleContext(
                        offer, FINGERPRINT, overworld, Identifier.parse("minecraft:the_nether")));
    }

    @Test
    void serverOfferRejectsTrailingBytes() {
        HorizonHandshake.ServerOffer offer = new HorizonHandshake.ServerOffer(
                ProtocolVersion.CURRENT,
                FINGERPRINT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of(),
                Set.of(Identifier.parse("minecraft:overworld")),
                true);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        HorizonHandshake.writeServerOffer(buffer, offer);
        buffer.writeByte(0);

        assertThrows(IllegalArgumentException.class,
                () -> HorizonHandshake.readServerOffer(buffer));
    }

    @Test
    void oversizedIdentifierSetIsRejected() {
        Set<Identifier> oversized = java.util.stream.IntStream.range(0, 65)
                .mapToObj(index -> Identifier.parse("farhorizon:test_" + index))
                .collect(java.util.stream.Collectors.toSet());

        assertThrows(IllegalArgumentException.class,
                () -> new HorizonHandshake.ServerOffer(
                        ProtocolVersion.CURRENT,
                        FINGERPRINT,
                        oversized,
                        Set.of(),
                        Set.of(),
                        true));
    }

    @Test
    void sessionManagerStoresAndRemovesNegotiatedSession() throws Exception {
        HorizonHandshake.ServerOffer serverOffer = new HorizonHandshake.ServerOffer(
                ProtocolVersion.CURRENT,
                FINGERPRINT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of(),
                Set.of(Identifier.parse("minecraft:overworld")),
                true);
        HorizonHandshake.ClientOffer clientOffer = new HorizonHandshake.ClientOffer(
                ProtocolVersion.CURRENT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of());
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
        HorizonSession session = new HorizonSession(
                negotiated,
                serverOffer,
                clientOffer,
                serverOffer.dimensions(),
                null,
                false);
        Identifier dimension = Identifier.parse("minecraft:overworld");
        HorizonSessionManager manager = new HorizonSessionManager();

        manager.store("Ayush_X (/15.204.197.187:44988)", session);
        assertEquals(session, manager.get("ayush_x").orElseThrow());

        HorizonSession verified = manager.confirmDimension("AYUSH_X", dimension).orElseThrow();
        assertTrue(verified.contextVerified());
        assertEquals(dimension, verified.verifiedDimension().orElseThrow());

        manager.remove("Ayush_X (/15.204.197.187:44988)");
        assertTrue(manager.get("Ayush_X").isEmpty());
    }

    @Test
    void sessionManagerDoesNotVerifyAnUnadvertisedDimension() throws Exception {
        HorizonHandshake.ServerOffer serverOffer = new HorizonHandshake.ServerOffer(
                ProtocolVersion.CURRENT,
                FINGERPRINT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of(),
                Set.of(Identifier.parse("minecraft:overworld")),
                true);
        HorizonHandshake.ClientOffer clientOffer = new HorizonHandshake.ClientOffer(
                ProtocolVersion.CURRENT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of());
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
        HorizonSession session = new HorizonSession(
                negotiated, serverOffer, clientOffer, serverOffer.dimensions(), null, false);
        HorizonSessionManager manager = new HorizonSessionManager();
        manager.store("Ayush_X", session);

        HorizonSession unchanged = manager.confirmDimension(
                "Ayush_X", Identifier.parse("minecraft:the_nether")).orElseThrow();

        assertFalse(unchanged.contextVerified());
    }

    @Test
    void sessionManagerBoundsEntriesAndSupportsServerShutdownCleanup() throws Exception {
        HorizonHandshake.ServerOffer serverOffer = new HorizonHandshake.ServerOffer(
                ProtocolVersion.CURRENT,
                FINGERPRINT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of(),
                Set.of(Identifier.parse("minecraft:overworld")),
                true);
        HorizonHandshake.ClientOffer clientOffer = new HorizonHandshake.ClientOffer(
                ProtocolVersion.CURRENT,
                Set.of(HorizonCapabilities.REGISTRY_MANIFEST),
                Set.of());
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
        HorizonSession session = new HorizonSession(
                negotiated, serverOffer, clientOffer, serverOffer.dimensions(), null, false);
        HorizonSessionManager manager = new HorizonSessionManager();

        for (int index = 0; index < HorizonSessionManager.MAX_SESSIONS; index++) {
            manager.store("player_" + index, session);
        }
        assertThrows(IllegalStateException.class, () -> manager.store("overflow", session));

        manager.clear();
        manager.store("overflow", session);
        assertEquals(1, manager.playerNames().size());
    }
}
