package io.github.gt_ayush.farhorizon.protocol;

public record ProtocolVersion(int major, int minor) {
    public static final ProtocolVersion CURRENT = new ProtocolVersion(1, 0);

    public ProtocolVersion {
        if (major < 1) {
            throw new IllegalArgumentException("Protocol major version must be positive");
        }
        if (minor < 0) {
            throw new IllegalArgumentException("Protocol minor version must not be negative");
        }
    }
}
