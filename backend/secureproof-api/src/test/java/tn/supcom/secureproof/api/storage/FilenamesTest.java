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

    @Test
    void resultIsAlwaysValidUtf16_soTheDatabaseAcceptsIt() {
        String lock = "🔒"; // one emoji = two UTF-16 units
        String cut = Filenames.sanitize("x".repeat(199) + lock + ".pdf");
        assertEquals("x".repeat(199), cut, "the emoji straddling the limit is dropped, not halved");
        assertEquals("a_b.pdf", Filenames.sanitize("a\uD83Db.pdf"));
        assertEquals("a" + lock + ".pdf", Filenames.sanitize("a" + lock + ".pdf"));
    }
}
