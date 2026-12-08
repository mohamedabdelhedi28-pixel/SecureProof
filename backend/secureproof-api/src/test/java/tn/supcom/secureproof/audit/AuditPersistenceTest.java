package tn.supcom.secureproof.audit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.persistence.JpaTestSupport;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The HMAC chain through a real database round trip: what is read back must verify
 * exactly (timestamps, unicode, long values), and raw SQL tampering must be detected.
 */
class AuditPersistenceTest {

    private JpaTestSupport db;
    private AuditStore store;
    private byte[] key;

    @BeforeEach
    void setUp() {
        db = new JpaTestSupport();
        store = db.transactional(AuditStore.class, new JpaAuditStore(db.em));
        key = new byte[32];
        new SecureRandom().nextBytes(key);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private ChainedAuditService newService() {
        ChainedAuditService s = new ChainedAuditService();
        s.init(key, store);
        return s;
    }

    private void recordSamples(ChainedAuditService svc) {
        svc.record(AuditEventType.LOGIN_SUCCESS, new AuditContext("user-1", "req-1", "10.0.0.7"), "SUCCESS", "Login alice@x.tn");
        svc.record(AuditEventType.DOCUMENT_UPLOAD, new AuditContext("user-1", "req-2", "::1"), "SUCCESS",
                "Imported contrat 🔒 été.pdf — 12 345 bytes");
        svc.record(AuditEventType.LOGIN_FAILURE, new AuditContext("x".repeat(300), "r".repeat(300), "1.2.3.4"),
                "FAILURE", "y".repeat(3000));
        svc.record(AuditEventType.ACCESS_DENIED, (AuditContext) null, "FAILURE", null);
    }

    private void sql(String statement) throws SQLException {
        try (Connection c = db.jdbc(); Statement st = c.createStatement()) {
            st.executeUpdate(statement);
        }
    }

    @Test
    void chainReadBackFromTheDatabase_verifies() {
        ChainedAuditService svc = newService();
        recordSamples(svc);
        assertEquals(4, svc.count());
        assertTrue(svc.verifyChain(), "values read from the DB must be exactly the ones that were signed");
    }

    @Test
    void chainContinuesAcrossARestart() {
        recordSamples(newService());
        ChainedAuditService restarted = newService();
        assertEquals(4, restarted.head().sequenceNumber());
        restarted.record(AuditEventType.LOGOUT, "user-1", "req-9", "SUCCESS", "after restart");
        List<AuditEntry> newest = restarted.latest(2, 0);
        assertEquals(5, newest.get(0).sequenceNumber());
        assertEquals(newest.get(1).hmac(), newest.get(0).prevHmac());
        assertTrue(restarted.verifyChain());
    }

    @Test
    void rowModifiedWithSql_isDetected() throws SQLException {
        ChainedAuditService svc = newService();
        recordSamples(svc);
        sql("UPDATE audit_log SET actor = 'someone-else' WHERE sequence_number = 2");
        assertFalse(svc.verifyChain());
    }

    @Test
    void rowDeletedWithSql_isDetected() throws SQLException {
        ChainedAuditService svc = newService();
        recordSamples(svc);
        sql("DELETE FROM audit_log WHERE sequence_number = 2");
        assertFalse(svc.verifyChain());
    }

    @Test
    void timestampShiftedWithSql_isDetected() throws SQLException {
        ChainedAuditService svc = newService();
        recordSamples(svc);
        sql("UPDATE audit_log SET created_at = DATEADD('SECOND', -3600, created_at) WHERE sequence_number = 1");
        assertFalse(svc.verifyChain(), "back-dating an event must be detected");
    }

    @Test
    void search_filtersAndCounts_andTreatsWildcardsLiterally() {
        ChainedAuditService svc = newService();
        recordSamples(svc);

        var byActor = new AuditQuery(null, "user-1", null, null, null, null);
        assertEquals(2, svc.count(byActor));
        assertEquals(2, svc.search(byActor, 10, 0).getFirst().sequenceNumber(), "newest first");

        assertEquals(1, svc.count(new AuditQuery(AuditEventType.ACCESS_DENIED, null, "FAILURE", null, null, null)));
        assertEquals(1, svc.count(new AuditQuery(null, null, null, null, null, "contrat")));
        assertEquals(0, svc.count(new AuditQuery(null, null, null, null, null, "%")), "% is not a wildcard");
        assertEquals(0, svc.count(new AuditQuery(null, null, null, null, null, "' OR '1'='1")));

        var now = java.time.Instant.now();
        assertEquals(4, svc.count(new AuditQuery(null, null, null, now.minusSeconds(60), now.plusSeconds(60), null)));
        assertEquals(0, svc.count(new AuditQuery(null, null, null, now.plusSeconds(60), null, null)));
    }
}
