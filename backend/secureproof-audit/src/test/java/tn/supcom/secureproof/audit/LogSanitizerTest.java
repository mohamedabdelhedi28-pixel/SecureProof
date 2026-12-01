package tn.supcom.secureproof.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LogSanitizerTest {

    @Test
    void lf_neutralised() {
        assertEquals("line1[CRLF]line2", LogSanitizer.sanitize("line1\nline2"));
    }

    @Test
    void cr_neutralised() {
        assertEquals("line1[CRLF]line2", LogSanitizer.sanitize("line1\rline2"));
    }

    @Test
    void crlf_neutralised() {
        assertEquals("line1[CRLF]line2", LogSanitizer.sanitize("line1\r\nline2"));
    }

    @Test
    void password_redacted() {
        String out = LogSanitizer.sanitize("user set password=s3cr3t");
        assertFalse(out.contains("s3cr3t"), "Password value must be redacted");
        assertTrue(out.contains("[REDACTED]"));
    }

    @Test
    void bearer_token_redacted() {
        String out = LogSanitizer.sanitize("Authorization: Bearer v4.public.abc123");
        assertFalse(out.contains("v4.public.abc123"));
        assertTrue(out.contains("[REDACTED]"));
    }

    @Test
    void key_value_redacted() {
        String out = LogSanitizer.sanitize("secret=mysupersecret");
        assertFalse(out.contains("mysupersecret"));
    }

    @Test
    void safe_input_passthrough() {
        String input = "User user-123 uploaded document doc-456 (1024 bytes)";
        assertEquals(input, LogSanitizer.sanitize(input));
    }

    @Test
    void null_returns_empty() {
        assertEquals("", LogSanitizer.sanitize(null));
    }
}
