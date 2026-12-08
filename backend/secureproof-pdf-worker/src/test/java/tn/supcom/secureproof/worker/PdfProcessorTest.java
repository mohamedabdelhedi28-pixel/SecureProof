package tn.supcom.secureproof.worker;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** EF-06 / EF-T2: hiding, extraction, invisibility and robustness of both techniques. */
class PdfProcessorTest {

    @TempDir
    Path dir;

    private final UUID id = UUID.randomUUID();

    private Path protectReport() throws Exception {
        Path in = TestPdfs.save(TestPdfs.textReport(3, 50), dir.resolve("in.pdf"));
        Path out = dir.resolve("out.pdf");
        PdfProcessor.ProtectResult r = PdfProcessor.protect(in, out, id);
        assertEquals(3, r.pages());
        assertEquals(Map.of(Technique.PDFSTEG, true, Technique.OPAC, true), r.applied());
        return out;
    }

    @Test
    void bothTechniquesRoundTrip() throws Exception {
        Path out = protectReport();
        PdfProcessor.ExtractResult r = PdfProcessor.extract(out);
        assertEquals(Optional.of(id), r.found().get(Technique.PDFSTEG));
        assertEquals(Optional.of(id), r.found().get(Technique.OPAC));
        assertNotEquals(-1, Files.mismatch(dir.resolve("in.pdf"), out), "protected file must differ");
    }

    @Test
    void originalDocumentCarriesNoIdentifier() throws Exception {
        Path in = TestPdfs.save(TestPdfs.textReport(3, 50), dir.resolve("plain.pdf"));
        PdfProcessor.ExtractResult r = PdfProcessor.extract(in);
        assertTrue(r.found().values().stream().allMatch(Optional::isEmpty));
    }

    /**
     * Invisibility measured on rendered pages (150 dpi). OPAC only adds invisible text
     * (rendering mode 3): pixel-identical. PDFSteg moves positions by at most 0.001 pt
     * (0.002 px): only the anti-aliasing of some glyph edges changes slightly. Criteria:
     * PSNR &ge; 50 dB (40 dB is the usual "imperceptible" threshold) and no pixel changes by
     * more than a quarter of the grey range (nothing appears or disappears).
     */
    @Test
    void protectionIsInvisible() throws Exception {
        Path out = protectReport();
        try (PDDocument a = Loader.loadPDF(dir.resolve("in.pdf").toFile());
             PDDocument b = Loader.loadPDF(out.toFile())) {
            PDFRenderer ra = new PDFRenderer(a);
            PDFRenderer rb = new PDFRenderer(b);
            for (int p = 0; p < a.getNumberOfPages(); p++) {
                ImageDiff d = ImageDiff.of(ra.renderImageWithDPI(p, 150), rb.renderImageWithDPI(p, 150));
                assertTrue(d.psnr() >= 50, "page " + (p + 1) + ": " + d);
                assertTrue(d.max() <= 64, "page " + (p + 1) + ": " + d);
            }
        }
    }

    @Test
    void opacAloneIsPixelIdentical() throws Exception {
        Path in = TestPdfs.save(TestPdfs.textReport(1, 50), dir.resolve("in.pdf"));
        Path out = dir.resolve("opac.pdf");
        try (PDDocument doc = Loader.loadPDF(in.toFile())) {
            assertTrue(new OpacTechnique().embed(doc, id));
            doc.save(out.toFile());
        }
        try (PDDocument a = Loader.loadPDF(in.toFile()); PDDocument b = Loader.loadPDF(out.toFile())) {
            ImageDiff d = ImageDiff.of(new PDFRenderer(a).renderImageWithDPI(0, 150),
                    new PDFRenderer(b).renderImageWithDPI(0, 150));
            assertEquals(0, d.max(), d.toString());
        }
    }

    @Test
    void extractedTextIsUnchanged() throws Exception {
        Path out = protectReport();
        assertEquals(TestPdfs.lines(text(dir.resolve("in.pdf"))), TestPdfs.lines(text(out)));
    }

    @Test
    void survivesResaveAndMetadataStripping() throws Exception {
        Path out = protectReport();
        Path resaved = dir.resolve("resaved.pdf");
        try (PDDocument doc = Loader.loadPDF(out.toFile())) {
            doc.setDocumentInformation(new PDDocumentInformation());
            doc.getDocumentCatalog().setMetadata(null);
            doc.save(resaved.toFile());
        }
        PdfProcessor.ExtractResult r = PdfProcessor.extract(resaved);
        assertEquals(Optional.of(id), r.found().get(Technique.PDFSTEG));
        assertEquals(Optional.of(id), r.found().get(Technique.OPAC));
    }

    @Test
    void survivesPageRemoval() throws Exception {
        Path out = protectReport();
        Path cut = dir.resolve("cut.pdf");
        try (PDDocument doc = Loader.loadPDF(out.toFile())) {
            doc.removePage(doc.getNumberOfPages() - 1);
            doc.save(cut.toFile());
        }
        // the copies sit on the first page(s): removing the last page keeps at least one
        PdfProcessor.ExtractResult r = PdfProcessor.extract(cut);
        assertTrue(r.found().values().stream().anyMatch(o -> o.equals(Optional.of(id))));
    }

    @Test
    void graphicsOnlyDocumentGetsPdfStegOnly() throws Exception {
        PDDocument doc = TestPdfs.blankPages(1);
        try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, doc.getPage(0))) {
            for (int i = 0; i < 120; i++) {
                cs.addRect(20 + i * 0.5f, 30 + i * 0.75f, 10.25f, 5.5f);
            }
            cs.stroke();
        }
        Path in = TestPdfs.save(doc, dir.resolve("shapes.pdf"));
        PdfProcessor.ProtectResult r = PdfProcessor.protect(in, dir.resolve("out.pdf"), id);
        assertTrue(r.applied().get(Technique.PDFSTEG));
        assertFalse(r.applied().get(Technique.OPAC));
        assertEquals(Optional.of(id), PdfProcessor.extract(dir.resolve("out.pdf")).found().get(Technique.PDFSTEG));
    }

    private static String text(Path pdf) throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            return new PDFTextStripper().getText(doc);
        }
    }
}
