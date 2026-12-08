package io.github.gt_ayush.farhorizon.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Set;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class ProtocolNegotiatorTest {
    private static final Identifier REGISTRY_MANIFEST = id("farhorizon:registry_manifest_v1");
    private static final Identifier DELTA_STREAM = id("farhorizon:delta_stream_v1");

    @Test
    void negotiatesLowestSharedMinorAndOnlySharedCapabilities() throws Exception {
        ProtocolNegotiator.Offer local = new ProtocolNegotiator.Offer(
                new ProtocolVersion(1, 2),
                Set.of(REGISTRY_MANIFEST, DELTA_STREAM),
                Set.of(REGISTRY_MANIFEST));
        ProtocolNegotiator.Offer remote = new ProtocolNegotiator.Offer(
                new ProtocolVersion(1, 0),
                Set.of(REGISTRY_MANIFEST, id("farhorizon:unknown_optional")),
                Set.of(REGISTRY_MANIFEST));

        ProtocolNegotiator.NegotiatedProtocol negotiated =
                ProtocolNegotiator.negotiate(local, remote);

        assertEquals(new ProtocolVersion(1, 0), negotiated.version());
        assertEquals(Set.of(REGISTRY_MANIFEST), negotiated.capabilities());
    }

    @Test
    void rejectsDifferentMajorVersions() {
        ProtocolNegotiator.Offer local = offer(new ProtocolVersion(1, 0), Set.of(), Set.of());
        ProtocolNegotiator.Offer remote = offer(new ProtocolVersion(2, 0), Set.of(), Set.of());

        assertThrows(ProtocolNegotiator.IncompatibleProtocolException.class,
                () -> ProtocolNegotiator.negotiate(local, remote));
    }

    @Test
    void rejectsCapabilitiesRequiredByEitherPeerWhenNotShared() {
        ProtocolNegotiator.Offer local = offer(
                ProtocolVersion.CURRENT, Set.of(REGISTRY_MANIFEST), Set.of(REGISTRY_MANIFEST));
        ProtocolNegotiator.Offer remote = offer(
                ProtocolVersion.CURRENT, Set.of(DELTA_STREAM), Set.of(DELTA_STREAM));

        assertThrows(ProtocolNegotiator.IncompatibleProtocolException.class,
                () -> ProtocolNegotiator.negotiate(local, remote));
    }

    @Test
    void offerCannotRequireAnUnsupportedCapability() {
        assertThrows(IllegalArgumentException.class, () -> offer(
                ProtocolVersion.CURRENT, Set.of(), Set.of(REGISTRY_MANIFEST)));
    }

    private static ProtocolNegotiator.Offer offer(
            ProtocolVersion version,
            Set<Identifier> supported,
            Set<Identifier> required) {
        return new ProtocolNegotiator.Offer(version, supported, required);
    }

    private static Identifier id(String value) {
        return Identifier.parse(value);
    }
}
