package io.github.gt_ayush.farhorizon.network;

import java.util.Objects;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record ServerContextPayload(Identifier activeDimension) implements CustomPacketPayload {
    public static final Type<ServerContextPayload> TYPE =
            new Type<>(Identifier.parse("farhorizon:server_context"));
    public static final StreamCodec<FriendlyByteBuf, ServerContextPayload> CODEC =
            StreamCodec.ofMember(ServerContextPayload::write, ServerContextPayload::new);

    public ServerContextPayload {
        Objects.requireNonNull(activeDimension, "activeDimension");
        if (activeDimension.toString().length() > 256) {
            throw new IllegalArgumentException("Dimension identifier exceeds the handshake limit");
        }
    }

    private ServerContextPayload(FriendlyByteBuf input) {
        this(Identifier.parse(input.readUtf(256)));
    }

    private void write(FriendlyByteBuf output) {
        output.writeUtf(activeDimension.toString(), 256);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
