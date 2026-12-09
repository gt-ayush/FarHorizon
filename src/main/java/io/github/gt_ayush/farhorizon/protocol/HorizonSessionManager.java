package io.github.gt_ayush.farhorizon.protocol;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public final class HorizonSessionManager {
    private final ConcurrentMap<Object, HorizonSession> sessions = new ConcurrentHashMap<>();

    public void store(Object listener, HorizonSession session) {
        sessions.put(listener, session);
    }

    public Optional<HorizonSession> get(Object listener) {
        return Optional.ofNullable(sessions.get(listener));
    }

    public void remove(Object listener) {
        sessions.remove(listener);
    }

    public Set<Object> listenerKeys() {
        return Set.copyOf(sessions.keySet());
    }
}
