package tn.supcom.secureproof.api.storage;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FilenamesTest {

    @Test
    void keepsNormalNames() {
        assertEquals("Contrat 2026.pdf", Filenames.sanitize("Contrat 2026.pdf"));
    }

    @Test
    void stripsDirectories() {
        assertEquals("passwd", Filenames.sanitize("../../etc/passwd"));
        assertEquals("a.pdf", Filenames.sanitize("C:\\Users\\x\\a.pdf"));
    }

    @Test
    void neutralisesControlAndHeaderCharacters() {
        String s = Filenames.sanitize("a\r\nSet-Cookie: x\".pdf");
        assertFalse(s.contains("\r") || s.contains("\n") || s.contains("\""));
    }

    @Test
    void hiddenEmptyOrHugeNames_areHandled() {
        assertEquals("htaccess", Filenames.sanitize(".htaccess"));
        assertEquals(Filenames.DEFAULT, Filenames.sanitize("   "));
        assertEquals(Filenames.DEFAULT, Filenames.sanitize(null));
        assertEquals(200, Filenames.sanitize("x".repeat(1000)).length());
    }
}
