package io.github.gt_ayush.farhorizon.protocol;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class HorizonSessionManager {
    private final ConcurrentMap<String, HorizonSession> sessions = new ConcurrentHashMap<>();

    public void store(String playerName, HorizonSession session) {
        sessions.put(normalizeName(playerName), session);
    }

    public Optional<HorizonSession> get(String playerName) {
        return Optional.ofNullable(sessions.get(normalizeName(playerName)));
    }

    public void remove(String playerName) {
        sessions.remove(normalizeName(playerName));
    }

    public Optional<HorizonSession> confirmDimension(
            String playerName,
            net.minecraft.resources.Identifier dimension) {
        String key = normalizeName(playerName);
        return Optional.ofNullable(sessions.computeIfPresent(
                key,
                (ignored, session) -> session.dimensions().contains(dimension)
                        ? session.withVerifiedDimension(dimension)
                        : session));
    }

    public Set<String> playerNames() {
        return Set.copyOf(sessions.keySet());
    }

    private static String normalizeName(String playerName) {
        return Objects.requireNonNull(playerName, "playerName").toLowerCase(Locale.ROOT);
    }
}
