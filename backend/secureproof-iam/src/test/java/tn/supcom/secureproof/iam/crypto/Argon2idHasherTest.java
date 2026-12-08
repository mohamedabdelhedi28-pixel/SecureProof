package tn.supcom.secureproof.iam.crypto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Argon2idHasherTest {

    @Test
    void hashAndVerify_correctPassword_returnsTrue() {
        char[] password = "SecurePass123!".toCharArray();
        String hash = Argon2idHasher.hash(password);
        assertTrue(Argon2idHasher.verify(password, hash));
    }

    @Test
    void verify_wrongPassword_returnsFalse() {
        char[] password = "correct-horse-battery".toCharArray();
        String hash = Argon2idHasher.hash(password);
        assertFalse(Argon2idHasher.verify("wrong-password".toCharArray(), hash));
    }

    @Test
    void samePassword_producesDifferentHashes_randomSalt() {
        char[] password = "samepassword".toCharArray();
        String h1 = Argon2idHasher.hash(password);
        String h2 = Argon2idHasher.hash(password);
        assertNotEquals(h1, h2, "Each call must use a fresh random salt");
    }

    @Test
    void storedFormat_hasTwoParts() {
        String stored = Argon2idHasher.hash("any".toCharArray());
        String[] parts = stored.split("\\$", 2);
        assertEquals(2, parts.length, "Stored format must be base64(salt)$base64(hash)");
        assertFalse(parts[0].isBlank());
        assertFalse(parts[1].isBlank());
    }

    @Test
    void malformedStoredValue_returnsFalse_neverThrows() {
        char[] pw = "x".toCharArray();
        assertFalse(Argon2idHasher.verify(pw, "no-dollar"));
        assertFalse(Argon2idHasher.verify(pw, "***$***"));
        assertFalse(Argon2idHasher.verify(pw, "YQ==$YQ=="));
        assertFalse(Argon2idHasher.verify(pw, null));
    }
}
