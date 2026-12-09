package io.github.gt_ayush.farhorizon.protocol;

import net.minecraft.resources.Identifier;

public final class HorizonCapabilities {
    public static final Identifier REGISTRY_MANIFEST =
            Identifier.parse("farhorizon:registry_manifest_v1");
    public static final Identifier HEIGHT_SAMPLE =
            Identifier.parse("farhorizon:height_sample_v1");
    public static final Identifier DELTA_STREAM =
            Identifier.parse("farhorizon:delta_stream_v1");
    public static final Identifier INTEREST_SUBSCRIPTION =
            Identifier.parse("farhorizon:interest_subscription_v1");

    private HorizonCapabilities() {
    }
}
