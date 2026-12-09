package io.github.gt_ayush.farhorizon.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
                serverOffer.dimensions());
        Object listener = new Object();
        HorizonSessionManager manager = new HorizonSessionManager();

        manager.store(listener, session);
        assertEquals(session, manager.get(listener).orElseThrow());

        manager.remove(listener);
        assertTrue(manager.get(listener).isEmpty());
    }
}
