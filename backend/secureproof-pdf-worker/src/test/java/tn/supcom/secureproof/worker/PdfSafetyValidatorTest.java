package tn.supcom.secureproof.worker;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** SEC-DOC-02/03/05: dangerous or out-of-bounds PDFs are refused, on import and on verification. */
class PdfSafetyValidatorTest {

    @TempDir
    Path dir;

    private Rejection protectRejection(PDDocument doc) throws Exception {
        Path in = TestPdfs.save(doc, dir.resolve("in.pdf"));
        return assertThrows(PdfProcessor.RejectedException.class,
                () -> PdfProcessor.protect(in, dir.resolve("out.pdf"), UUID.randomUUID())).reason;
    }

    private Rejection extractRejection(PDDocument doc) throws Exception {
        Path in = TestPdfs.save(doc, dir.resolve("x.pdf"));
        return assertThrows(PdfProcessor.RejectedException.class, () -> PdfProcessor.extract(in)).reason;
    }

    @Test
    void javascriptOpenActionIsRejected() throws Exception {
        assertEquals(Rejection.JAVASCRIPT, protectRejection(TestPdfs.withOpenActionJavaScript()));
        assertEquals(Rejection.JAVASCRIPT, extractRejection(TestPdfs.withOpenActionJavaScript()));
    }

    @Test
    void javascriptNestedInAnnotationIsRejected() throws Exception {
        assertEquals(Rejection.JAVASCRIPT, protectRejection(TestPdfs.withNestedJavaScript()));
    }

    @Test
    void launchActionIsRejected() throws Exception {
        assertEquals(Rejection.LAUNCH_ACTION, protectRejection(TestPdfs.withLaunchAction()));
    }

    @Test
    void embeddedFileIsRejected() throws Exception {
        assertEquals(Rejection.EMBEDDED_FILE, protectRejection(TestPdfs.withEmbeddedFile()));
    }

    @Test
    void encryptedIsRejected() throws Exception {
        assertEquals(Rejection.ENCRYPTED, protectRejection(TestPdfs.encrypted()));
    }

    @Test
    void moreThan200PagesIsRejected() throws Exception {
        assertEquals(Rejection.TOO_MANY_PAGES, protectRejection(TestPdfs.blankPages(201)));
    }

    @Test
    void malformedIsRejected() throws Exception {
        Path in = TestPdfs.malformed(dir.resolve("bad.pdf"));
        assertEquals(Rejection.MALFORMED, assertThrows(PdfProcessor.RejectedException.class,
                () -> PdfProcessor.protect(in, dir.resolve("out.pdf"), UUID.randomUUID())).reason);
        assertEquals(Rejection.MALFORMED,
                assertThrows(PdfProcessor.RejectedException.class, () -> PdfProcessor.extract(in)).reason);
    }

    @Test
    void documentWithoutCarriersHasNoCapacity() throws Exception {
        assertEquals(Rejection.NO_CAPACITY, protectRejection(TestPdfs.blankPages(3)));
    }
}
