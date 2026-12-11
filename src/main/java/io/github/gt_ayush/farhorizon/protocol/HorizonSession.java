package io.github.gt_ayush.farhorizon.protocol;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.Identifier;

public record HorizonSession(
        ProtocolNegotiator.NegotiatedProtocol negotiated,
        HorizonHandshake.ServerOffer serverOffer,
        HorizonHandshake.ClientOffer clientOffer,
        Set<Identifier> dimensions,
        Identifier activeDimension,
        boolean contextVerified) {
    public HorizonSession {
        Objects.requireNonNull(negotiated, "negotiated");
        Objects.requireNonNull(serverOffer, "serverOffer");
        Objects.requireNonNull(clientOffer, "clientOffer");
        dimensions = Set.copyOf(dimensions);
        if (contextVerified) {
            Objects.requireNonNull(activeDimension, "activeDimension");
            if (!dimensions.contains(activeDimension)) {
                throw new IllegalArgumentException("Active dimension was not offered by the server");
            }
        } else if (activeDimension != null) {
            throw new IllegalArgumentException("An unverified session cannot have an active dimension");
        }
    }

    public boolean horizonEnabled() {
        return serverOffer.horizonEnabled();
    }

    public Optional<Identifier> verifiedDimension() {
        return Optional.ofNullable(activeDimension);
    }

    public HorizonSession withVerifiedDimension(Identifier dimension) {
        return new HorizonSession(
                negotiated, serverOffer, clientOffer, dimensions, dimension, true);
    }
}
