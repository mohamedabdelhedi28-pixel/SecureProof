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
        storage = new PdfStorage(tmp.resolve("docs"));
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

    @Test
    void filesAreEncrypted_withAFreshNonceEachTime() throws Exception {
        byte[] content = "%PDF-1.7 confidential".getBytes();
        byte[] first = Files.readAllBytes(storage.pathFor(storage.store(content)));
        byte[] second = Files.readAllBytes(storage.pathFor(storage.store(content)));
        assertFalse(new String(first, java.nio.charset.StandardCharsets.ISO_8859_1).contains("confidential"));
        assertFalse(java.util.Arrays.equals(first, second));
    }

    @Test
    void modifiedOrSwappedFile_isRefused() throws Exception {
        String a = storage.store("%PDF-a".getBytes());
        String b = storage.store("%PDF-b".getBytes());
        Files.copy(storage.pathFor(a), storage.pathFor(b), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        assertThrows(IllegalStateException.class, () -> storage.read(b), "file moved under another name");

        byte[] file = Files.readAllBytes(storage.pathFor(a));
        file[file.length - 1] ^= 1;
        Files.write(storage.pathFor(a), file);
        assertThrows(IllegalStateException.class, () -> storage.read(a), "one bit flipped");
    }

    @Test
    void keyRotation_keepsOlderFilesReadable() {
        byte[] v1 = new byte[32];
        byte[] v2 = new byte[32];
        v2[0] = 1;
        Path dir = tmp.resolve("rotation");
        String old = new PdfStorage(dir, new StorageCipher(1, java.util.Map.of(1, v1)), false)
                .store("%PDF-old".getBytes());
        var rotated = new PdfStorage(dir, new StorageCipher(2, java.util.Map.of(1, v1, 2, v2)), false);
        assertArrayEquals("%PDF-old".getBytes(), rotated.read(old));
        assertArrayEquals("%PDF-new".getBytes(), rotated.read(rotated.store("%PDF-new".getBytes())));
    }

    @Test
    void plaintextFile_isRefused_unlessTransitionModeIsOn() throws Exception {
        Path dir = tmp.resolve("legacy");
        var cipher = new StorageCipher(1, java.util.Map.of(1, new byte[32]));
        var strict = new PdfStorage(dir, cipher, false);
        String key = java.util.UUID.randomUUID().toString();
        Files.write(strict.pathFor(key), "%PDF-legacy".getBytes());
        assertThrows(IllegalStateException.class, () -> strict.read(key));
        assertArrayEquals("%PDF-legacy".getBytes(), new PdfStorage(dir, cipher, true).read(key));
    }
}
