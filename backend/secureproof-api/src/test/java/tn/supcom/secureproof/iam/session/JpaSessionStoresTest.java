package tn.supcom.secureproof.iam.session;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.persistence.JpaTestSupport;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/** Revocations and login locks in the database (same package as LoginThrottle for its test constructor). */
class JpaSessionStoresTest {

    private JpaTestSupport db;
    private SessionRevocationList revocations;
    private LoginLockStore locks;

    @BeforeEach
    void setUp() {
        db = new JpaTestSupport();
        revocations = db.transactional(SessionRevocationList.class, new JpaSessionRevocationList(db.em));
        locks = db.transactional(LoginLockStore.class, new JpaLoginLockStore(db.em));
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private long count(String table) throws SQLException {
        try (Connection c = db.jdbc(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    @Test
    void revocation_isPersisted_andIdempotent() throws SQLException {
        long exp = Instant.now().getEpochSecond() + 1800;
        revocations.revoke("jti-1", exp);
        revocations.revoke("jti-1", exp);
        assertTrue(revocations.isRevoked("jti-1"));
        assertFalse(revocations.isRevoked("jti-2"));
        assertEquals(1, count("revoked_sessions"));
    }

    @Test
    void expiredRevocations_arePurged() throws SQLException {
        long now = Instant.now().getEpochSecond();
        revocations.revoke("old", now - 1);
        revocations.revoke("fresh", now + 1800);
        assertFalse(revocations.isRevoked("old"), "purged: the token itself has expired anyway");
        assertTrue(revocations.isRevoked("fresh"));
        assertEquals(1, count("revoked_sessions"));
    }

    @Test
    void absurdJti_isIgnored() {
        revocations.revoke(null, 0);
        revocations.revoke("x".repeat(500), 0);
        assertFalse(revocations.isRevoked(null));
        assertFalse(revocations.isRevoked("x".repeat(500)));
    }

    @Test
    void loginLock_survivesARestart_andIsStoredHashed() throws SQLException {
        long[] now = {System.currentTimeMillis()};
        LoginThrottle before = new LoginThrottle(locks, () -> now[0]);
        for (int i = 0; i < LoginThrottle.MAX_FAILURES; i++) before.recordFailure("victim@x.tn");

        LoginThrottle afterRestart = new LoginThrottle(locks, () -> now[0]); // fresh memory, same DB
        assertEquals(15 * 60, afterRestart.lockedForSeconds("victim@x.tn"));
        assertEquals(0, afterRestart.lockedForSeconds("other@x.tn"));

        try (Connection c = db.jdbc(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT key_hash FROM login_locks")) {
            assertTrue(rs.next());
            assertEquals(LoginThrottle.hash("victim@x.tn"), rs.getString(1));
            assertFalse(rs.getString(1).contains("victim"));
        }

        now[0] += LoginThrottle.LOCK_DURATION_MS;
        assertEquals(0, afterRestart.lockedForSeconds("victim@x.tn"), "lock lifts after 15 min");
    }

    @Test
    void lock_isExtendedNeverShortened_andUnlockRemovesIt() {
        long future = System.currentTimeMillis() + 3_600_000;
        locks.lock("h", future);
        locks.lock("h", future - 1000);
        assertEquals(future, locks.lockedUntil("h").orElseThrow());
        locks.unlock("h");
        assertTrue(locks.lockedUntil("h").isEmpty());
    }

    @Test
    void expiredLocks_arePurgedOnTheNextLock() throws SQLException {
        locks.lock("expired", System.currentTimeMillis() - 1);
        locks.lock("active", System.currentTimeMillis() + 60_000);
        assertEquals(1, count("login_locks"));
    }
}
