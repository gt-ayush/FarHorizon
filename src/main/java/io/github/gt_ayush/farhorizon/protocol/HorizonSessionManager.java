package io.github.gt_ayush.farhorizon.protocol;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class HorizonSessionManager {
    public static final int MAX_SESSIONS = 4096;

    private final ConcurrentMap<String, HorizonSession> sessions = new ConcurrentHashMap<>();

    public synchronized void store(String playerName, HorizonSession session) {
        String key = normalizeName(playerName);
        if (!sessions.containsKey(key) && sessions.size() >= MAX_SESSIONS) {
            throw new IllegalStateException("FarHorizon session limit reached");
        }
        sessions.put(key, session);
    }

    public Optional<HorizonSession> get(String playerName) {
        return Optional.ofNullable(sessions.get(normalizeName(playerName)));
    }

    public void remove(String playerName) {
        sessions.remove(normalizeName(playerName));
    }

    public void clear() {
        sessions.clear();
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
        String normalized = Objects.requireNonNull(playerName, "playerName");
        int addressStart = normalized.indexOf(" (");
        if (addressStart >= 0) {
            normalized = normalized.substring(0, addressStart);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }
}
