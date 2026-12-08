package tn.supcom.secureproof.api.integrity;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** SEC-INT-02: HMAC of the association, versioned keys. */
class IntegrityKeyRingTest {

    static byte[] key(int fill) {
        byte[] k = new byte[32];
        Arrays.fill(k, (byte) fill);
        return k;
    }

    private static final IntegrityKeyRing.Association A = new IntegrityKeyRing.Association(
            "doc-1", "3f2b9c4e-8d1a-4c7b-9e6f-0a1b2c3d4e5f", "a".repeat(64), "b".repeat(64));

    @Test
    void sealVerifies_andAnyChangedFieldBreaksIt() {
        IntegrityKeyRing ring = new IntegrityKeyRing(1, Map.of(1, key(1)));
        IntegrityKeyRing.Seal seal = ring.seal(A);
        assertEquals(1, seal.keyVersion());
        assertTrue(ring.verify(A, 1, seal.hmacHex()));

        assertFalse(ring.verify(new IntegrityKeyRing.Association("doc-2", A.embeddedId(), A.originalSha256(), A.protectedSha256()), 1, seal.hmacHex()));
        assertFalse(ring.verify(new IntegrityKeyRing.Association(A.documentId(), "3f2b9c4e-8d1a-4c7b-9e6f-0a1b2c3d4e50", A.originalSha256(), A.protectedSha256()), 1, seal.hmacHex()));
        assertFalse(ring.verify(new IntegrityKeyRing.Association(A.documentId(), A.embeddedId(), "c".repeat(64), A.protectedSha256()), 1, seal.hmacHex()));
        assertFalse(ring.verify(new IntegrityKeyRing.Association(A.documentId(), A.embeddedId(), A.originalSha256(), "c".repeat(64)), 1, seal.hmacHex()));
    }

    @Test
    void fieldBoundariesMatter() {
        IntegrityKeyRing ring = new IntegrityKeyRing(1, Map.of(1, key(1)));
        var x = new IntegrityKeyRing.Association("ab", "c", "d", "e");
        var y = new IntegrityKeyRing.Association("a", "bc", "d", "e");
        assertNotEquals(ring.seal(x).hmacHex(), ring.seal(y).hmacHex());
    }

    @Test
    void rotation_newDocumentsUseTheNewKey_oldOnesStillVerify() {
        IntegrityKeyRing v1 = new IntegrityKeyRing(1, Map.of(1, key(1)));
        IntegrityKeyRing.Seal old = v1.seal(A);

        IntegrityKeyRing v2 = new IntegrityKeyRing(2, Map.of(1, key(1), 2, key(2)));
        IntegrityKeyRing.Seal fresh = v2.seal(A);
        assertEquals(2, fresh.keyVersion());
        assertNotEquals(old.hmacHex(), fresh.hmacHex());
        assertTrue(v2.verify(A, 1, old.hmacHex()));
        assertTrue(v2.verify(A, 2, fresh.hmacHex()));
        assertFalse(v2.verify(A, 2, old.hmacHex()), "the version is part of the check");
    }

    @Test
    void unknownVersionOrMalformedValue_isFalse() {
        IntegrityKeyRing ring = new IntegrityKeyRing(1, Map.of(1, key(1)));
        String hmac = ring.seal(A).hmacHex();
        assertFalse(ring.verify(A, 7, hmac));
        assertFalse(ring.verify(A, 1, null));
        assertFalse(ring.verify(A, 1, "zz".repeat(32)));
        assertFalse(ring.verify(A, 1, hmac.substring(2)));
    }

    @Test
    void invalidKeys_areRefused() {
        assertThrows(IllegalArgumentException.class, () -> new IntegrityKeyRing(2, Map.of(1, key(1))));
        assertThrows(IllegalArgumentException.class, () -> new IntegrityKeyRing(1, Map.of(1, new byte[16])));
        assertFalse(new IntegrityKeyRing(1, Map.of(1, key(1))).toString().contains("1111"));
    }
}
