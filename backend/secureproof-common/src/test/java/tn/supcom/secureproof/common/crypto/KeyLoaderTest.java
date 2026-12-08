package tn.supcom.secureproof.common.crypto;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.common.config.Settings;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class KeyLoaderTest {

    private static final String KEY = "secureproof.test.key";

    @AfterEach
    void clear() {
        System.clearProperty(KEY);
        System.clearProperty(Settings.MODE);
    }

    @Test
    void configuredKey_isDecoded() {
        byte[] raw = new byte[32];
        raw[0] = 7;
        System.setProperty(KEY, Base64.getEncoder().encodeToString(raw));
        assertArrayEquals(raw, KeyLoader.load(KEY, 32));
    }

    @Test
    void wrongLength_isRejected() {
        System.setProperty(KEY, Base64.getEncoder().encodeToString(new byte[16]));
        assertThrows(IllegalStateException.class, () -> KeyLoader.load(KEY, 32));
    }

    @Test
    void invalidBase64_isRejected_withoutEchoingTheSecret() {
        System.setProperty(KEY, "not*base64*secret-value");
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> KeyLoader.load(KEY, 32));
        assertFalse(e.getMessage().contains("secret-value"));
    }

    @Test
    void missingKey_inProd_failsClosed() {
        assertThrows(IllegalStateException.class, () -> KeyLoader.load(KEY, 32));
    }

    @Test
    void missingKey_inDev_givesRandomEphemeralKey() {
        System.setProperty(Settings.MODE, "dev");
        byte[] a = KeyLoader.load(KEY, 32);
        byte[] b = KeyLoader.load(KEY, 32);
        assertEquals(32, a.length);
        assertFalse(java.util.Arrays.equals(a, b));
    }
}
