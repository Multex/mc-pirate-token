package com.piratetoken.session;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks active Pirate Token shop sessions keyed by player UUID.
 * Consuming a session removes it atomically before validating, preventing replay and double-claim dupes.
 */
public final class TokenSessionManager {
    public record TokenSession(UUID sessionId, long expiresAtTick) {
    }

    public static final TokenSessionManager INSTANCE = new TokenSessionManager();

    private final ConcurrentHashMap<UUID, TokenSession> sessions = new ConcurrentHashMap<>();

    public TokenSession openSession(UUID playerId, long currentTick, int timeoutTicks) {
        Objects.requireNonNull(playerId, "playerId");
        long safeTimeout = Math.max(0L, timeoutTicks);
        TokenSession session = new TokenSession(UUID.randomUUID(), currentTick + safeTimeout);
        sessions.put(playerId, session);
        return session;
    }

    public boolean consumeSession(UUID playerId, UUID sessionId, long currentTick) {
        if (playerId == null) {
            return false;
        }
        // Remove atomically first so concurrent or replayed packets can never claim twice.
        TokenSession removed = sessions.remove(playerId);
        return removed != null
                && sessionId != null
                && removed.sessionId().equals(sessionId)
                && currentTick <= removed.expiresAtTick();
    }

    public void clearPlayer(UUID playerId) {
        if (playerId != null) {
            sessions.remove(playerId);
        }
    }

    public void clearAll() {
        sessions.clear();
    }
}
