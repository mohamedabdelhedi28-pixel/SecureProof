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
