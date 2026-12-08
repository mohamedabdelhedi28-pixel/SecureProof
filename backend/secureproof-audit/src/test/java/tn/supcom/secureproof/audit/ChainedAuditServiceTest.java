package tn.supcom.secureproof.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.security.SecureRandom;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChainedAuditServiceTest {

    private ChainedAuditService svc;

    @BeforeEach
    void setUp() {
        svc = new ChainedAuditService();
        svc.init(randomKey());
    }

    private static byte[] randomKey() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return k;
    }

    @SuppressWarnings("unchecked")
    private List<AuditEntry> rawLog() throws Exception {
        Field f = ChainedAuditService.class.getDeclaredField("log");
        f.setAccessible(true);
        return (List<AuditEntry>) f.get(svc);
    }

    @Test
    void emptyLog_chainIsValid() {
        assertTrue(svc.verifyChain());
    }

    @Test
    void recordAndVerify_chainRemainsValid() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "user-1", "corr-1", "SUCCESS", "Login OK");
        svc.record(AuditEventType.DOCUMENT_UPLOAD, new AuditContext("user-1", "corr-2", "10.0.0.7"), "SUCCESS", "doc.pdf");
        assertEquals(2, svc.getLog().size());
        assertEquals("10.0.0.7", svc.getLog().get(1).sourceIp());
        assertTrue(svc.verifyChain());
    }

    @Test
    void sequences_monotonicallyIncreasing() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.LOGIN_FAILURE, "u2", "c2", "FAILURE", "d2");
        svc.record(AuditEventType.ACCESS_DENIED, "u3", "c3", "FAILURE", "d3");
        List<AuditEntry> log = svc.getLog();
        assertEquals(1L, log.get(0).sequenceNumber());
        assertEquals(2L, log.get(1).sequenceNumber());
        assertEquals(3L, log.get(2).sequenceNumber());
        assertEquals(3L, svc.head().sequenceNumber());
        assertEquals(log.get(2).hmac(), svc.head().hmac());
    }

    @Test
    void prevHmac_linksConsecutiveEntries() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.DOCUMENT_UPLOAD, "u1", "c2", "SUCCESS", "d2");
        List<AuditEntry> log = svc.getLog();
        assertEquals(log.get(0).hmac(), log.get(1).prevHmac(),
                "Second entry's prevHmac must equal first entry's hmac");
    }

    @Test
    void genesisEntry_prevHmacIsAllZeros() {
        svc.record(AuditEventType.REGISTER_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        assertEquals("0".repeat(64), svc.getLog().get(0).prevHmac());
    }

    @Test
    void sensitiveDetail_isSanitizedBeforeStorage() {
        svc.record(AuditEventType.LOGIN_FAILURE, "u1", "c1", "FAILURE", "password=mysecret");
        String stored = svc.getLog().get(0).detail();
        assertFalse(stored.contains("mysecret"), "Sensitive data must not reach the audit log");
    }

    @Test
    void crlfInActor_isNeutralised() {
        svc.record(AuditEventType.LOGIN_FAILURE, "evil\r\nFAKE ENTRY", "c1", "FAILURE", "d");
        assertFalse(svc.getLog().get(0).actor().contains("\n"));
    }

    @Test
    void modifiedEntry_breaksChain() throws Exception {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.DOCUMENT_DELETE, "u1", "c2", "SUCCESS", "deleted doc 42");
        List<AuditEntry> log = rawLog();
        AuditEntry e = log.get(1);
        log.set(1, new AuditEntry(e.sequenceNumber(), e.eventType(), "someone-else", e.correlationId(),
                e.sourceIp(), e.timestamp(), e.outcome(), e.detail(), e.prevHmac(), e.hmac()));
        assertFalse(svc.verifyChain(), "Changing the actor must be detected");
    }

    @Test
    void deletedEntry_breaksChain() throws Exception {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.DOCUMENT_DELETE, "u1", "c2", "SUCCESS", "d2");
        svc.record(AuditEventType.LOGOUT, "u1", "c3", "SUCCESS", "d3");
        rawLog().remove(1);
        assertFalse(svc.verifyChain(), "Removing an entry in the middle must be detected");
    }

    @Test
    void insertedEntry_breaksChain() throws Exception {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        AuditEntry first = svc.getLog().get(0);
        rawLog().add(new AuditEntry(2, AuditEventType.LOGOUT, "u1", "c9", "-", first.timestamp(),
                "SUCCESS", "forged", first.hmac(), "f".repeat(64)));
        assertFalse(svc.verifyChain(), "A forged entry without the key must be detected");
    }

    @Test
    void differentKey_cannotValidateChain() throws Exception {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        ChainedAuditService other = new ChainedAuditService();
        other.init(randomKey());
        Field f = ChainedAuditService.class.getDeclaredField("log");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<AuditEntry> otherLog = (List<AuditEntry>) f.get(other);
        otherLog.addAll(svc.getLog());
        assertFalse(other.verifyChain());
    }

    @Test
    void lengthPrefixedEncoding_isUnambiguous() {
        assertNotEquals(
                new String(ChainedAuditService.lengthPrefixed("a|b", "c")),
                new String(ChainedAuditService.lengthPrefixed("a", "b|c")));
    }

    @Test
    void shortKey_isRejected() {
        ChainedAuditService s = new ChainedAuditService();
        assertThrows(IllegalArgumentException.class, () -> s.init(new byte[16]));
    }
}
