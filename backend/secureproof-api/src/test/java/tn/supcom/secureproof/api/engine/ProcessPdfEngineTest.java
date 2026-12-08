package tn.supcom.secureproof.api.engine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Starts the REAL isolated worker (SEC-DOC-09). Needs the packaged worker jar
 * ({@code mvn package}, as in CI); skipped by a plain {@code mvn test} on a clean tree.
 */
class ProcessPdfEngineTest {

    @TempDir
    Path work;

    private Path jar;

    @BeforeEach
    void requireWorker() {
        String p = System.getProperty("secureproof.test.worker-jar");
        assumeTrue(p != null && Files.isRegularFile(Path.of(p)), "worker jar not packaged");
        jar = Path.of(p);
    }

    private ProcessPdfEngine engine(Duration timeout, int concurrent, int queued) {
        return new ProcessPdfEngine(new ProcessPdfEngine.Config(ProcessPdfEngine.currentJava(), jar, work,
                List.of(), timeout, concurrent, queued, Duration.ofSeconds(60)));
    }

    @Test
    void protectThenExtract_inSeparateProcesses() throws Exception {
        ProcessPdfEngine engine = engine(Duration.ofSeconds(60), 2, 20);
        UUID id = UUID.randomUUID();
        PdfEngine.Protected p = engine.protect(MiniPdf.text(100), id);
        assertEquals(1, p.pages());
        assertEquals(Set.of(Technique.PDFSTEG, Technique.OPAC), p.techniques());
        assertTrue(ProcessPdfEngine.startsWithPdfSignature(p.pdf()));

        PdfEngine.Extracted e = engine.extract(p.pdf());
        assertEquals(Map.of(Technique.PDFSTEG, id, Technique.OPAC, id), e.ids());
        assertTrue(engine.extract(MiniPdf.text(100)).ids().isEmpty());

        try (var leftovers = Files.list(work)) {
            assertTrue(leftovers.noneMatch(f -> f.getFileName().toString().startsWith("job-")),
                    "job directories must be deleted");
        }
    }

    /** EF-12/13 end to end: seeds derived in WildFly, passed through the job's params file. */
    @Test
    void markThenDetect_inSeparateProcesses() throws Exception {
        ProcessPdfEngine engine = engine(Duration.ofSeconds(60), 2, 20);
        UUID id = UUID.randomUUID();
        byte[] protectedPdf = engine.protect(MiniPdf.text(100), id).pdf();
        var ring = new tn.supcom.secureproof.api.integrity.IntegrityKeyRing(1, Map.of(1, new byte[32]));
        MarkingKeys alice = ring.markingKeys(1, UUID.randomUUID().toString(), 0x0123456789abcdefL);
        MarkingKeys bob = ring.markingKeys(1, UUID.randomUUID().toString(), 0xfedcba9876543210L);

        PdfEngine.Marked m = engine.mark(protectedPdf, alice);
        assertEquals(1, m.pages());
        assertEquals(1, m.markedPages());
        assertEquals(Map.of(Technique.PDFSTEG, id, Technique.OPAC, id), engine.extract(m.pdf()).ids());

        PdfEngine.Detected d = engine.detect(m.pdf(), List.of(bob, alice));
        assertEquals(1, d.images());
        assertFalse(d.scores().get(0).watermark());
        assertFalse(d.scores().get(0).fingerprint());
        assertTrue(d.scores().get(1).watermark(), d.toString());
        assertEquals(64, d.scores().get(1).agreement());
        assertEquals(0, engine.detect(protectedPdf, List.of(alice)).images());

        try (var leftovers = Files.list(work)) {
            assertTrue(leftovers.noneMatch(f -> f.getFileName().toString().startsWith("job-")),
                    "job directories (and the seeds in them) must be deleted");
        }
    }

    @Test
    void dangerousPdf_isRejected() {
        PdfEngine.Rejected r = assertThrows(PdfEngine.Rejected.class,
                () -> engine(Duration.ofSeconds(60), 2, 20).extract(MiniPdf.withJavaScript()));
        assertEquals(Rejection.JAVASCRIPT, r.reason());
    }

    @Test
    void tooSlow_isKilledAndRejected() {
        PdfEngine.Rejected r = assertThrows(PdfEngine.Rejected.class,
                () -> engine(Duration.ofMillis(50), 2, 20).extract(MiniPdf.text(10)));
        assertEquals(Rejection.TIMEOUT, r.reason());
    }

    @Test
    void environment_isEmptiedOfSecrets() {
        Map<String, String> env = new HashMap<>(Map.of(
                "SECUREPROOF_DB_PASSWORD", "secret", "SECUREPROOF_AUDIT_HMAC_KEY", "k", "PATH", "/bin",
                "SystemRoot", "C:\\Windows"));
        ProcessPdfEngine.sanitizeEnvironment(env, work);
        assertFalse(env.keySet().stream().anyMatch(k -> k.startsWith("SECUREPROOF")));
        assertEquals("C:\\Windows", env.get("SystemRoot"));
        assertEquals(work.toString(), env.get("TMP"));
    }
}
