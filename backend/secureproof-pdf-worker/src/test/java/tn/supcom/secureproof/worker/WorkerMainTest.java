package tn.supcom.secureproof.worker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.engine.EngineProtocol;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The stdout protocol parsed by WildFly. */
class WorkerMainTest {

    @TempDir
    Path dir;

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

    private int run(String... args) throws Exception {
        return WorkerMain.run(args, new PrintStream(buffer, true, StandardCharsets.UTF_8));
    }

    private List<String> lines() {
        return buffer.toString(StandardCharsets.UTF_8).lines().toList();
    }

    @Test
    void protectThenExtract() throws Exception {
        TestPdfs.save(TestPdfs.textReport(2, 60), dir.resolve(EngineProtocol.INPUT_FILE));
        String id = UUID.randomUUID().toString();
        assertEquals(EngineProtocol.EXIT_OK, run("protect", dir.toString(), id));
        assertEquals(List.of("status=OK", "pages=2", "technique.PDFSTEG=APPLIED", "technique.OPAC=APPLIED"), lines());

        Path job2 = Files.createDirectory(dir.resolve("job2"));
        Files.copy(dir.resolve(EngineProtocol.OUTPUT_FILE), job2.resolve(EngineProtocol.INPUT_FILE));
        buffer.reset();
        assertEquals(EngineProtocol.EXIT_OK, run("extract", job2.toString()));
        assertEquals(List.of("status=OK", "pages=2", "technique.PDFSTEG=" + id, "technique.OPAC=" + id), lines());
    }

    @Test
    void rejectionIsReportedWithReason() throws Exception {
        TestPdfs.save(TestPdfs.withOpenActionJavaScript(), dir.resolve(EngineProtocol.INPUT_FILE));
        assertEquals(EngineProtocol.EXIT_REJECTED, run("extract", dir.toString()));
        assertEquals(List.of("status=REJECTED", "reason=JAVASCRIPT"), lines());
    }

    private static String hex(MarkingKeys k) {
        java.util.HexFormat h = java.util.HexFormat.of();
        return h.formatHex(k.wmSeed()) + ":" + h.formatHex(k.fpSeed()) + ":" + String.format("%016x", k.fingerprint());
    }

    private static void params(Path job, String... lines) throws Exception {
        Files.writeString(job.resolve(EngineProtocol.PARAMS_FILE), String.join("\n", lines) + "\n", StandardCharsets.US_ASCII);
    }

    @Test
    void markThenDetect() throws Exception {
        TestPdfs.save(TestPdfs.textReport(2, 60), dir.resolve(EngineProtocol.INPUT_FILE));
        MarkingKeys k = MarkingTest.randomKeys();
        String[] p = hex(k).split(":");
        params(dir, "wm.seed=" + p[0], "fp.seed=" + p[1], "fp.id=" + p[2]);
        assertEquals(EngineProtocol.EXIT_OK, run("mark", dir.toString()));
        assertEquals(List.of("status=OK", "pages=2", "marked.pages=2"), lines());

        Path job2 = Files.createDirectory(dir.resolve("job2"));
        Files.copy(dir.resolve(EngineProtocol.OUTPUT_FILE), job2.resolve(EngineProtocol.INPUT_FILE));
        params(job2, "candidate.0=" + hex(MarkingTest.randomKeys()), "candidate.1=" + hex(k));
        buffer.reset();
        assertEquals(EngineProtocol.EXIT_OK, run("detect", job2.toString()));
        List<String> out = lines();
        assertEquals(List.of("status=OK", "pages=2", "images=1"), out.subList(0, 3));
        assertTrue(Integer.parseInt(out.get(3).substring("wm.0=".length())) < 60, out.toString());
        assertTrue(Integer.parseInt(out.get(5).substring("wm.1=".length())) >= 60, out.toString());
        assertEquals("fp.1=64", out.get(6));
        assertEquals(7, out.size());
    }

    @Test
    void malformedParametersAreErrors() throws Exception {
        TestPdfs.save(TestPdfs.textReport(1, 60), dir.resolve(EngineProtocol.INPUT_FILE));
        String[] p = hex(MarkingTest.randomKeys()).split(":");
        assertEquals(EngineProtocol.EXIT_ERROR, run("mark", dir.toString())); // no params file
        params(dir, "wm.seed=" + p[0], "fp.seed=" + p[1]);
        assertEquals(EngineProtocol.EXIT_ERROR, run("mark", dir.toString()));
        params(dir, "wm.seed=" + p[0], "fp.seed=" + p[1], "fp.id=" + p[2], "extra=1");
        assertEquals(EngineProtocol.EXIT_ERROR, run("mark", dir.toString()));
        params(dir, "wm.seed=" + p[0].toUpperCase(), "fp.seed=" + p[1], "fp.id=" + p[2]);
        assertEquals(EngineProtocol.EXIT_ERROR, run("mark", dir.toString()));
        params(dir, "wm.seed=" + p[0], "wm.seed=" + p[0], "fp.id=" + p[2]);
        assertEquals(EngineProtocol.EXIT_ERROR, run("mark", dir.toString()));
        params(dir, "candidate.1=" + String.join(":", p)); // must start at 0
        assertEquals(EngineProtocol.EXIT_ERROR, run("detect", dir.toString()));
        params(dir, "candidate.0=" + p[0] + ":" + p[1]);
        assertEquals(EngineProtocol.EXIT_ERROR, run("detect", dir.toString()));
        String[] many = new String[EngineProtocol.MAX_CANDIDATES + 1];
        for (int i = 0; i < many.length; i++) many[i] = "candidate." + i + "=" + String.join(":", p);
        params(dir, many);
        assertEquals(EngineProtocol.EXIT_ERROR, run("detect", dir.toString()));
        Files.writeString(dir.resolve(EngineProtocol.PARAMS_FILE), "x".repeat(EngineProtocol.MAX_PARAMS_BYTES + 1));
        assertEquals(EngineProtocol.EXIT_ERROR, run("detect", dir.toString()));
        assertTrue(lines().stream().allMatch("status=ERROR"::equals));
        assertTrue(Files.notExists(dir.resolve(EngineProtocol.OUTPUT_FILE)));
    }

    @Test
    void badArgumentsAreErrors() throws Exception {
        TestPdfs.save(TestPdfs.textReport(1, 5), dir.resolve(EngineProtocol.INPUT_FILE));
        assertEquals(EngineProtocol.EXIT_ERROR, run());
        assertEquals(EngineProtocol.EXIT_ERROR, run("protect", dir.toString(), "not-a-uuid"));
        assertEquals(EngineProtocol.EXIT_ERROR, run("protect", dir.toString()));
        assertEquals(EngineProtocol.EXIT_ERROR, run("delete", dir.toString()));
        assertEquals(EngineProtocol.EXIT_ERROR, run("extract", dir.resolve("missing").toString()));
        assertTrue(lines().stream().allMatch("status=ERROR"::equals));
    }
}
