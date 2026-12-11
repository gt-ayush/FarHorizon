package io.github.gt_ayush.farhorizon.network;

import java.util.Objects;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record ClientContextPayload(String registryFingerprint, Identifier dimension)
        implements CustomPacketPayload {
    public static final Type<ClientContextPayload> TYPE =
            new Type<>(Identifier.parse("farhorizon:client_context"));
    public static final StreamCodec<FriendlyByteBuf, ClientContextPayload> CODEC =
            StreamCodec.ofMember(ClientContextPayload::write, ClientContextPayload::new);

    public ClientContextPayload {
        Objects.requireNonNull(registryFingerprint, "registryFingerprint");
        Objects.requireNonNull(dimension, "dimension");
        if (!registryFingerprint.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Registry fingerprint must be 64 lowercase hexadecimal characters");
        }
        if (dimension.toString().length() > 256) {
            throw new IllegalArgumentException("Dimension identifier exceeds the handshake limit");
        }
    }

    private ClientContextPayload(FriendlyByteBuf input) {
        this(input.readUtf(64), Identifier.parse(input.readUtf(256)));
    }

    private void write(FriendlyByteBuf output) {
        output.writeUtf(registryFingerprint, 64);
        output.writeUtf(dimension.toString(), 256);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
