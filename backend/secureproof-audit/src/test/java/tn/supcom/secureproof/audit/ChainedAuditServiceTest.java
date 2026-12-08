package tn.supcom.secureproof.audit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.security.SecureRandom;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChainedAuditServiceTest {

    private byte[] key;
    private InMemoryAuditStore store;
    private ChainedAuditService svc;

    @BeforeEach
    void setUp() {
        key = randomKey();
        store = new InMemoryAuditStore();
        svc = newService(key, store);
    }

    private static ChainedAuditService newService(byte[] key, AuditStore store) {
        ChainedAuditService s = new ChainedAuditService();
        s.init(key, store);
        return s;
    }

    private static byte[] randomKey() {
        byte[] k = new byte[32];
        new SecureRandom().nextBytes(k);
        return k;
    }

    private List<AuditEntry> oldestFirst() {
        return store.range(1, Integer.MAX_VALUE);
    }

    @Test
    void emptyLog_chainIsValid() {
        assertTrue(svc.verifyChain());
        assertEquals(0, svc.head().sequenceNumber());
    }

    @Test
    void recordAndVerify_chainRemainsValid() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "user-1", "corr-1", "SUCCESS", "Login OK");
        svc.record(AuditEventType.DOCUMENT_UPLOAD, new AuditContext("user-1", "corr-2", "10.0.0.7"), "SUCCESS", "doc.pdf");
        assertEquals(2, svc.count());
        assertEquals("10.0.0.7", oldestFirst().get(1).sourceIp());
        assertTrue(svc.verifyChain());
    }

    @Test
    void sequences_monotonicallyIncreasing() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.LOGIN_FAILURE, "u2", "c2", "FAILURE", "d2");
        svc.record(AuditEventType.ACCESS_DENIED, "u3", "c3", "FAILURE", "d3");
        List<AuditEntry> log = oldestFirst();
        assertEquals(1L, log.get(0).sequenceNumber());
        assertEquals(2L, log.get(1).sequenceNumber());
        assertEquals(3L, log.get(2).sequenceNumber());
        assertEquals(3L, svc.head().sequenceNumber());
        assertEquals(log.get(2).hmac(), svc.head().hmac());
    }

    @Test
    void latest_isNewestFirst_withPaging() {
        for (int i = 1; i <= 5; i++) svc.record(AuditEventType.LOGOUT, "u", "c" + i, "SUCCESS", "d" + i);
        List<AuditEntry> page = svc.latest(2, 1);
        assertEquals(List.of(4L, 3L), page.stream().map(AuditEntry::sequenceNumber).toList());
    }

    @Test
    void prevHmac_linksConsecutiveEntries() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.DOCUMENT_UPLOAD, "u1", "c2", "SUCCESS", "d2");
        List<AuditEntry> log = oldestFirst();
        assertEquals(log.get(0).hmac(), log.get(1).prevHmac(),
                "Second entry's prevHmac must equal first entry's hmac");
    }

    @Test
    void genesisEntry_prevHmacIsAllZeros() {
        svc.record(AuditEventType.REGISTER_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        assertEquals("0".repeat(64), oldestFirst().get(0).prevHmac());
    }

    @Test
    void chainContinuesAfterRestart() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "before restart");
        ChainedAuditService restarted = newService(key, store);
        restarted.record(AuditEventType.LOGOUT, "u1", "c2", "SUCCESS", "after restart");
        List<AuditEntry> log = oldestFirst();
        assertEquals(2L, log.get(1).sequenceNumber());
        assertEquals(log.get(0).hmac(), log.get(1).prevHmac());
        assertTrue(restarted.verifyChain());
    }

    @Test
    void sequenceTakenByAnotherNode_isRetriedFromTheRealHead() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        ChainedAuditService otherNode = newService(key, store);
        otherNode.record(AuditEventType.LOGIN_SUCCESS, "u2", "c2", "SUCCESS", "d2"); // takes #2
        assertThrows(IllegalStateException.class,
                () -> svc.record(AuditEventType.LOGOUT, "u1", "c3", "SUCCESS", "d3")); // #2 again
        svc.record(AuditEventType.LOGOUT, "u1", "c3", "SUCCESS", "d3"); // head reloaded -> #3
        assertEquals(3, svc.count());
        assertTrue(svc.verifyChain());
    }

    @Test
    void verifyChain_readsInBatches() {
        for (int i = 0; i < 1201; i++) svc.record(AuditEventType.LOGOUT, "u", "c", "SUCCESS", "d" + i);
        assertTrue(svc.verifyChain());
        store.rows.remove(1100);
        assertFalse(svc.verifyChain(), "a hole in the third batch must be detected");
    }

    @Test
    void sensitiveDetail_isSanitizedBeforeStorage() {
        svc.record(AuditEventType.LOGIN_FAILURE, "u1", "c1", "FAILURE", "password=mysecret");
        String stored = oldestFirst().get(0).detail();
        assertFalse(stored.contains("mysecret"), "Sensitive data must not reach the audit log");
    }

    @Test
    void crlfInActor_isNeutralised() {
        svc.record(AuditEventType.LOGIN_FAILURE, "evil\r\nFAKE ENTRY", "c1", "FAILURE", "d");
        assertFalse(oldestFirst().get(0).actor().contains("\n"));
    }

    @Test
    void oversizedValues_areCappedToTheColumnSize_andStillVerify() {
        svc.record(AuditEventType.DOCUMENT_UPLOAD, "a".repeat(500), "r".repeat(500), "FAILURE", "x".repeat(5000));
        AuditEntry e = oldestFirst().get(0);
        assertEquals(ChainedAuditService.MAX_ACTOR, e.actor().length());
        assertEquals(ChainedAuditService.MAX_REQUEST_ID, e.correlationId().length());
        assertEquals(ChainedAuditService.MAX_DETAIL, e.detail().length());
        assertTrue(svc.verifyChain());
    }

    @Test
    void clean_neverSplitsACharacter_andReplacesLoneSurrogates() {
        String emoji = "🔒"; // one character, two UTF-16 units
        assertEquals("ab", ChainedAuditService.clean("ab" + emoji, 3));
        assertEquals("ab" + emoji, ChainedAuditService.clean("ab" + emoji, 4));
        assertEquals("a�b", ChainedAuditService.clean("a\uD83Db", 10));
    }

    @Test
    void modifiedEntry_breaksChain() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.DOCUMENT_DELETE, "u1", "c2", "SUCCESS", "deleted doc 42");
        AuditEntry e = store.rows.get(1);
        store.rows.set(1, new AuditEntry(e.sequenceNumber(), e.eventType(), "someone-else", e.correlationId(),
                e.sourceIp(), e.timestamp(), e.outcome(), e.detail(), e.prevHmac(), e.hmac()));
        assertFalse(svc.verifyChain(), "Changing the actor must be detected");
    }

    @Test
    void deletedEntry_breaksChain() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        svc.record(AuditEventType.DOCUMENT_DELETE, "u1", "c2", "SUCCESS", "d2");
        svc.record(AuditEventType.LOGOUT, "u1", "c3", "SUCCESS", "d3");
        store.rows.remove(1);
        assertFalse(svc.verifyChain(), "Removing an entry in the middle must be detected");
    }

    @Test
    void insertedEntry_breaksChain() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        AuditEntry first = oldestFirst().get(0);
        store.rows.add(new AuditEntry(2, AuditEventType.LOGOUT, "u1", "c9", "-", first.timestamp(),
                "SUCCESS", "forged", first.hmac(), "f".repeat(64)));
        assertFalse(svc.verifyChain(), "A forged entry without the key must be detected");
    }

    @Test
    void differentKey_cannotValidateChain() {
        svc.record(AuditEventType.LOGIN_SUCCESS, "u1", "c1", "SUCCESS", "d1");
        ChainedAuditService other = newService(randomKey(), store);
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
