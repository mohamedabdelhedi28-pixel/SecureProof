package tn.supcom.secureproof.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChainedAuditServiceTest {

    private ChainedAuditService svc;

    @BeforeEach
    void setUp() {
        svc = new ChainedAuditService();
        svc.init();
    }

    @Test
    void emptyLog_chainIsValid() {
        assertTrue(svc.verifyChain());
    }

    @Test
    void recordAndVerify_chainRemainsValid() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "user-1", "corr-1", "SUCCESS", "Login OK");
        svc.record(AuditEventType.DOCUMENT_UPLOAD, "user-1", "corr-2", "SUCCESS", "doc.pdf");
        assertEquals(2, svc.getLog().size());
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
}
