package tn.supcom.secureproof.api.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class PdfStorageTest {

    @TempDir Path tmp;
    private PdfStorage storage;

    @BeforeEach
    void setUp() {
        storage = new PdfStorage();
        storage.init(tmp.resolve("docs"));
    }

    @Test
    void storeAndRead_roundTrip_withRandomName() throws Exception {
        byte[] content = "%PDF-1.7 test".getBytes();
        String key = storage.store(content);
        assertArrayEquals(content, storage.read(key));
        try (var files = Files.list(tmp.resolve("docs"))) {
            assertEquals(key + ".pdf", files.findFirst().orElseThrow().getFileName().toString());
        }
    }

    @Test
    void pathTraversalKeys_areRejected() {
        for (String bad : new String[]{"../../etc/passwd", "..\\..\\windows\\win.ini", "/etc/passwd",
                "a.pdf", "", null}) {
            assertThrows(IllegalArgumentException.class, () -> storage.pathFor(bad), String.valueOf(bad));
        }
    }

    @Test
    void delete_removesFile() {
        String key = storage.store(new byte[]{1, 2, 3});
        storage.delete(key);
        assertFalse(Files.exists(storage.pathFor(key)));
    }
}
