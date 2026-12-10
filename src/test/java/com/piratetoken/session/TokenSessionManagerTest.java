package com.piratetoken.session;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TokenSessionManagerTest {
    @Test
    void opensAndConsumesValidSession() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID playerId = UUID.randomUUID();

        TokenSessionManager.TokenSession session = manager.openSession(playerId, 100L, 200);
        assertNotNull(session.sessionId());
        assertEquals(300L, session.expiresAtTick());

        assertTrue(manager.consumeSession(playerId, session.sessionId(), 150L));
    }

    @Test
    void rejectsDoubleConsumeReplay() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID playerId = UUID.randomUUID();

        TokenSessionManager.TokenSession session = manager.openSession(playerId, 100L, 200);
        assertTrue(manager.consumeSession(playerId, session.sessionId(), 120L));
        assertFalse(manager.consumeSession(playerId, session.sessionId(), 120L));
    }

    @Test
    void rejectsWrongSessionIdAndInvalidatesActiveSession() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID playerId = UUID.randomUUID();

        TokenSessionManager.TokenSession session = manager.openSession(playerId, 100L, 200);
        assertFalse(manager.consumeSession(playerId, UUID.randomUUID(), 120L));
        // Atomic remove-first invalidates the session on tampered claim attempts too.
        assertFalse(manager.consumeSession(playerId, session.sessionId(), 120L));
    }

    @Test
    void acceptsBoundaryTickAndRejectsExpiredTick() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        TokenSessionManager.TokenSession s1 = manager.openSession(p1, 100L, 50);
        assertTrue(manager.consumeSession(p1, s1.sessionId(), 150L));

        TokenSessionManager.TokenSession s2 = manager.openSession(p2, 100L, 50);
        assertFalse(manager.consumeSession(p2, s2.sessionId(), 151L));
    }

    @Test
    void reopeningSessionInvalidatesOldSessionAndAcceptsNewSession() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID playerId = UUID.randomUUID();

        TokenSessionManager.TokenSession first = manager.openSession(playerId, 100L, 200);
        TokenSessionManager.TokenSession second = manager.openSession(playerId, 120L, 200);
        assertNotEquals(first.sessionId(), second.sessionId());
        assertFalse(manager.consumeSession(playerId, first.sessionId(), 130L));

        TokenSessionManager.TokenSession third = manager.openSession(playerId, 140L, 200);
        TokenSessionManager.TokenSession fourth = manager.openSession(playerId, 145L, 200);
        assertNotEquals(third.sessionId(), fourth.sessionId());
        assertTrue(manager.consumeSession(playerId, fourth.sessionId(), 150L));
    }

    @Test
    void clearPlayerInvalidatesOnlyTargetPlayer() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        TokenSessionManager.TokenSession s1 = manager.openSession(p1, 100L, 200);
        TokenSessionManager.TokenSession s2 = manager.openSession(p2, 100L, 200);

        manager.clearPlayer(p1);
        assertFalse(manager.consumeSession(p1, s1.sessionId(), 110L));
        assertTrue(manager.consumeSession(p2, s2.sessionId(), 110L));
    }

    @Test
    void clearAllClearsEverySession() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        TokenSessionManager.TokenSession s1 = manager.openSession(p1, 100L, 200);
        TokenSessionManager.TokenSession s2 = manager.openSession(p2, 100L, 200);

        manager.clearAll();
        assertFalse(manager.consumeSession(p1, s1.sessionId(), 110L));
        assertFalse(manager.consumeSession(p2, s2.sessionId(), 110L));
    }

    @Test
    void playerSessionsAreIsolated() {
        TokenSessionManager manager = new TokenSessionManager();
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        TokenSessionManager.TokenSession s1 = manager.openSession(p1, 100L, 200);
        assertFalse(manager.consumeSession(p2, s1.sessionId(), 110L));
        assertTrue(manager.consumeSession(p1, s1.sessionId(), 110L));
    }
}
