package io.github.gt_ayush.farhorizon.protocol;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.resources.Identifier;

public final class ProtocolNegotiator {
    private ProtocolNegotiator() {
    }

    public static NegotiatedProtocol negotiate(Offer local, Offer remote)
            throws IncompatibleProtocolException {
        Objects.requireNonNull(local, "local");
        Objects.requireNonNull(remote, "remote");

        if (local.version().major() != remote.version().major()) {
            throw new IncompatibleProtocolException(
                    "Protocol major versions differ: local "
                            + local.version().major() + ", remote " + remote.version().major());
        }

        Set<Identifier> commonCapabilities = new HashSet<>(local.supportedCapabilities());
        commonCapabilities.retainAll(remote.supportedCapabilities());

        Set<Identifier> missingRequired = new HashSet<>(local.requiredCapabilities());
        missingRequired.addAll(remote.requiredCapabilities());
        missingRequired.removeAll(commonCapabilities);
        if (!missingRequired.isEmpty()) {
            throw new IncompatibleProtocolException(
                    "Required capabilities are not shared: " + missingRequired);
        }

        ProtocolVersion negotiatedVersion = new ProtocolVersion(
                local.version().major(),
                Math.min(local.version().minor(), remote.version().minor()));
        return new NegotiatedProtocol(negotiatedVersion, commonCapabilities);
    }

    public record Offer(
            ProtocolVersion version,
            Set<Identifier> supportedCapabilities,
            Set<Identifier> requiredCapabilities) {
        public Offer {
            Objects.requireNonNull(version, "version");
            supportedCapabilities = Set.copyOf(supportedCapabilities);
            requiredCapabilities = Set.copyOf(requiredCapabilities);
            if (!supportedCapabilities.containsAll(requiredCapabilities)) {
                throw new IllegalArgumentException("Required capabilities must also be supported");
            }
        }
    }

    public record NegotiatedProtocol(
            ProtocolVersion version,
            Set<Identifier> capabilities) {
        public NegotiatedProtocol {
            Objects.requireNonNull(version, "version");
            capabilities = Set.copyOf(capabilities);
        }
    }

    public static final class IncompatibleProtocolException extends Exception {
        public IncompatibleProtocolException(String message) {
            super(message);
        }
    }
}
