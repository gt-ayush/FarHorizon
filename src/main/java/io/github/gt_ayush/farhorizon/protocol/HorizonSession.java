package io.github.gt_ayush.farhorizon.protocol;

import java.util.Objects;
import java.util.Set;
import net.minecraft.resources.Identifier;

public record HorizonSession(
        ProtocolNegotiator.NegotiatedProtocol negotiated,
        HorizonHandshake.ServerOffer serverOffer,
        HorizonHandshake.ClientOffer clientOffer,
        Set<Identifier> dimensions) {
    public HorizonSession {
        Objects.requireNonNull(negotiated, "negotiated");
        Objects.requireNonNull(serverOffer, "serverOffer");
        Objects.requireNonNull(clientOffer, "clientOffer");
        dimensions = Set.copyOf(dimensions);
    }

    public boolean horizonEnabled() {
        return serverOffer.horizonEnabled();
    }
}
