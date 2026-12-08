package tn.supcom.secureproof.common.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SettingsTest {

    @AfterEach
    void clear() {
        System.clearProperty("secureproof.test.list");
        System.clearProperty("secureproof.test.int");
        System.clearProperty(Settings.MODE);
    }

    @Test
    void envName_isUpperSnakeCase() {
        assertEquals("SECUREPROOF_AUDIT_HMAC_KEY", Settings.toEnvName("secureproof.audit.hmac-key"));
    }

    @Test
    void list_isTrimmedAndSkipsEmptyItems() {
        System.setProperty("secureproof.test.list", " https://a.tn , ,https://b.tn ");
        assertEquals(List.of("https://a.tn", "https://b.tn"), Settings.getList("secureproof.test.list", List.of()));
    }

    @Test
    void invalidInteger_failsLoudly() {
        System.setProperty("secureproof.test.int", "abc");
        assertThrows(IllegalStateException.class, () -> Settings.getInt("secureproof.test.int", 1));
    }

    @Test
    void mode_defaultsToProd() {
        assertFalse(Settings.isDevMode());
        System.setProperty(Settings.MODE, "dev");
        assertTrue(Settings.isDevMode());
    }
}
