package io.github.gt_ayush.farhorizon.protocol;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;

public final class HorizonHandshake {
    public static final int FORMAT_VERSION = 1;
    public static final int MAX_CAPABILITIES = 64;
    public static final int MAX_DIMENSIONS = 64;
    public static final int MAX_IDENTIFIER_LENGTH = 256;

    private HorizonHandshake() {
    }

    public record ServerOffer(
            ProtocolVersion protocol,
            String registryFingerprint,
            Set<Identifier> supportedCapabilities,
            Set<Identifier> requiredCapabilities,
            Set<Identifier> dimensions,
            boolean horizonEnabled) {
        public ServerOffer {
            Objects.requireNonNull(protocol, "protocol");
            Objects.requireNonNull(registryFingerprint, "registryFingerprint");
            supportedCapabilities = Set.copyOf(supportedCapabilities);
            requiredCapabilities = Set.copyOf(requiredCapabilities);
            dimensions = Set.copyOf(dimensions);
            validateSet(supportedCapabilities, "supportedCapabilities");
            validateSet(requiredCapabilities, "requiredCapabilities");
            validateSet(dimensions, "dimensions");
            if (!supportedCapabilities.containsAll(requiredCapabilities)) {
                throw new IllegalArgumentException("Required capabilities must be supported");
            }
            if (registryFingerprint.length() != 64) {
                throw new IllegalArgumentException("Registry fingerprint must contain 64 characters");
            }
        }
    }

    public record ClientOffer(
            ProtocolVersion protocol,
            Set<Identifier> supportedCapabilities,
            Set<Identifier> requiredCapabilities) {
        public ClientOffer {
            Objects.requireNonNull(protocol, "protocol");
            supportedCapabilities = Set.copyOf(supportedCapabilities);
            requiredCapabilities = Set.copyOf(requiredCapabilities);
            validateSet(supportedCapabilities, "supportedCapabilities");
            validateSet(requiredCapabilities, "requiredCapabilities");
            if (!supportedCapabilities.containsAll(requiredCapabilities)) {
                throw new IllegalArgumentException("Required capabilities must be supported");
            }
        }
    }

    public static void writeServerOffer(FriendlyByteBuf output, ServerOffer offer) {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(offer, "offer");
        output.writeVarInt(FORMAT_VERSION);
        output.writeVarInt(offer.protocol().major());
        output.writeVarInt(offer.protocol().minor());
        output.writeUtf(offer.registryFingerprint(), 64);
        writeIdentifiers(output, offer.supportedCapabilities());
        writeIdentifiers(output, offer.requiredCapabilities());
        writeIdentifiers(output, offer.dimensions());
        output.writeBoolean(offer.horizonEnabled());
    }

    public static ServerOffer readServerOffer(FriendlyByteBuf input) {
        Objects.requireNonNull(input, "input");
        int formatVersion = input.readVarInt();
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported Horizon handshake format: " + formatVersion);
        }
        ProtocolVersion protocol = new ProtocolVersion(input.readVarInt(), input.readVarInt());
        String fingerprint = input.readUtf(64);
        Set<Identifier> supported = readIdentifiers(input);
        Set<Identifier> required = readIdentifiers(input);
        Set<Identifier> dimensions = readIdentifiers(input);
        boolean enabled = input.readBoolean();
        return new ServerOffer(protocol, fingerprint, supported, required, dimensions, enabled);
    }

    public static void writeClientOffer(FriendlyByteBuf output, ClientOffer offer) {
        Objects.requireNonNull(output, "output");
        Objects.requireNonNull(offer, "offer");
        output.writeVarInt(FORMAT_VERSION);
        output.writeVarInt(offer.protocol().major());
        output.writeVarInt(offer.protocol().minor());
        writeIdentifiers(output, offer.supportedCapabilities());
        writeIdentifiers(output, offer.requiredCapabilities());
    }

    public static ClientOffer readClientOffer(FriendlyByteBuf input) {
        Objects.requireNonNull(input, "input");
        int formatVersion = input.readVarInt();
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("Unsupported Horizon handshake format: " + formatVersion);
        }
        ProtocolVersion protocol = new ProtocolVersion(input.readVarInt(), input.readVarInt());
        Set<Identifier> supported = readIdentifiers(input);
        Set<Identifier> required = readIdentifiers(input);
        return new ClientOffer(protocol, supported, required);
    }

    public static Set<Identifier> standardServerCapabilities(boolean horizonEnabled) {
        if (!horizonEnabled) {
            return Set.of();
        }
        return Set.of(
                HorizonCapabilities.REGISTRY_MANIFEST,
                HorizonCapabilities.HEIGHT_SAMPLE,
                HorizonCapabilities.INTEREST_SUBSCRIPTION,
                HorizonCapabilities.DELTA_STREAM);
    }

    private static void validateSet(Set<Identifier> values, String name) {
        if (values.size() > MAX_CAPABILITIES) {
            throw new IllegalArgumentException(name + " exceeds the handshake limit");
        }
        for (Identifier value : values) {
            Objects.requireNonNull(value, name);
            if (value.toString().length() > MAX_IDENTIFIER_LENGTH) {
                throw new IllegalArgumentException(name + " contains an oversized identifier");
            }
        }
    }

    private static void writeIdentifiers(FriendlyByteBuf output, Set<Identifier> identifiers) {
        if (identifiers.size() > MAX_CAPABILITIES) {
            throw new IllegalArgumentException("Identifier set exceeds the handshake limit");
        }
        output.writeVarInt(identifiers.size());
        List<Identifier> ordered = new ArrayList<>(identifiers);
        ordered.sort((left, right) -> left.toString().compareTo(right.toString()));
        for (Identifier identifier : ordered) {
            output.writeIdentifier(identifier);
        }
    }

    private static Set<Identifier> readIdentifiers(FriendlyByteBuf input) {
        int count = input.readVarInt();
        if (count < 0 || count > MAX_CAPABILITIES) {
            throw new IllegalArgumentException("Invalid Horizon identifier count: " + count);
        }
        Set<Identifier> identifiers = new HashSet<>();
        for (int index = 0; index < count; index++) {
            Identifier identifier = input.readIdentifier();
            if (identifier.toString().length() > MAX_IDENTIFIER_LENGTH) {
                throw new IllegalArgumentException("Horizon identifier exceeds its length limit");
            }
            identifiers.add(identifier);
        }
        if (identifiers.size() != count) {
            throw new IllegalArgumentException("Horizon identifier set contains duplicates");
        }
        return Set.copyOf(identifiers);
    }
}
