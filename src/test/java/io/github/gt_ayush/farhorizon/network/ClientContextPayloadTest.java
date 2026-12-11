package io.github.gt_ayush.farhorizon.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class ClientContextPayloadTest {
    @Test
    void contextPayloadRoundTripsWithBoundedFingerprint() {
        ClientContextPayload payload = new ClientContextPayload(
                "a".repeat(64), Identifier.parse("minecraft:overworld"));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());

        ClientContextPayload.CODEC.encode(buffer, payload);
        ClientContextPayload decoded = ClientContextPayload.CODEC.decode(buffer);

        assertEquals(payload, decoded);
    }

    @Test
    void contextPayloadRejectsMalformedFingerprint() {
        assertThrows(IllegalArgumentException.class,
                () -> new ClientContextPayload("not-a-fingerprint",
                        Identifier.parse("minecraft:overworld")));
    }
}
