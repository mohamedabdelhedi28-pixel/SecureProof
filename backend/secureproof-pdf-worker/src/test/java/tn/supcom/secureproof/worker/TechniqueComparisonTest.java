package tn.supcom.secureproof.worker;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSFloat;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSNumber;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdfwriter.ContentStreamWriter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * EF-T1 / EF-T2: compares the two techniques on the same documents and attacks.
 *
 * The assertions document the COMPLEMENTARITY that justifies applying both: an attacker who
 * strips invisible text defeats OPAC but not PDFSteg; one who normalises coordinates defeats
 * PDFSteg but not OPAC. With the environment variable {@code SECUREPROOF_REPORT=<file>} it also writes the measured
 * comparison table used in docs/rapport_comparatif_steganographie.md.
 */
class TechniqueComparisonTest {

    @TempDir
    Path dir;

    private final UUID id = UUID.randomUUID();
    private final PdfStegTechnique pdfSteg = new PdfStegTechnique();
    private final OpacTechnique opac = new OpacTechnique();

    // ---- attacks ------------------------------------------------------------------------------

    /** Full rewrite by another tool + metadata removed. */
    static void resaveStripMetadata(PDDocument d) {
        d.setDocumentInformation(new PDDocumentInformation());
        d.getDocumentCatalog().setMetadata(null);
    }

    static void removeLastPage(PDDocument d) {
        d.removePage(d.getNumberOfPages() - 1);
    }

    /** Removes every text-showing operation drawn in rendering mode 3 (invisible text). */
    static void stripInvisibleText(PDDocument d) {
        rewriteContents(d, tokens -> {
            List<Object> out = new ArrayList<>();
            List<Object> pending = new ArrayList<>();
            float tr = 0;
            List<Float> stack = new ArrayList<>();
            for (Object t : tokens) {
                if (!(t instanceof Operator op)) {
                    pending.add(t);
                    continue;
                }
                switch (op.getName()) {
                    case "q" -> stack.add(tr);
                    case "Q" -> tr = stack.isEmpty() ? 0 : stack.removeLast();
                    case "Tr" -> tr = pending.isEmpty() || !(pending.getFirst() instanceof COSNumber n) ? 0 : n.floatValue();
                    default -> { }
                }
                boolean show = switch (op.getName()) {
                    case "Tj", "TJ", "'", "\"" -> true;
                    default -> false;
                };
                if (!(show && tr == 3f)) {
                    out.addAll(pending);
                    out.add(op);
                }
                pending.clear();
            }
            out.addAll(pending);
            tokens.clear();
            tokens.addAll(out);
        });
    }

    /** "Optimiser" that rounds every number of the content to 2 decimals. */
    static void roundCoordinates(PDDocument d) {
        rewriteContents(d, tokens -> {
            for (int i = 0; i < tokens.size(); i++) {
                tokens.set(i, round(tokens.get(i)));
            }
        });
    }

    private static Object round(Object t) {
        if (t instanceof COSFloat f) {
            try {
                return new COSFloat(BigDecimal.valueOf(f.floatValue()).setScale(2, RoundingMode.HALF_UP).toPlainString());
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        if (t instanceof COSArray a) {
            for (int j = 0; j < a.size(); j++) {
                COSBase b = a.get(j);
                Object r = round(b);
                if (r != b) a.set(j, (COSBase) r);
            }
        }
        return t;
    }

    private static void rewriteContents(PDDocument d, Consumer<List<Object>> change) {
        try {
            for (PDPage page : d.getPages()) {
                if (!page.hasContents()) continue;
                List<Object> tokens = new PDFStreamParser(page).parse();
                change.accept(tokens);
                PDStream s = new PDStream(d);
                try (OutputStream out = s.createOutputStream(COSName.FLATE_DECODE)) {
                    new ContentStreamWriter(out).writeTokens(tokens);
                }
                page.setContents(s);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Best-case simulation of print + scan: every page replaced by its 150 dpi image (a real
     * scan adds blur, skew and noise). Content-based techniques cannot survive this.
     */
    static PDDocument rasterize(PDDocument d) throws IOException {
        PDDocument out = new PDDocument();
        PDFRenderer r = new PDFRenderer(d);
        for (int i = 0; i < d.getNumberOfPages(); i++) {
            PDPage src = d.getPage(i);
            PDPage page = new PDPage(src.getMediaBox());
            out.addPage(page);
            var image = org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(out, r.renderImageWithDPI(i, 150));
            try (var cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(out, page)) {
                cs.drawImage(image, 0, 0, src.getMediaBox().getWidth(), src.getMediaBox().getHeight());
            }
        }
        return out;
    }

    static final Map<String, Consumer<PDDocument>> ATTACKS = new LinkedHashMap<>();
    static {
        ATTACKS.put("Ré-enregistrement complet + métadonnées supprimées", TechniqueComparisonTest::resaveStripMetadata);
        ATTACKS.put("Suppression de la dernière page", TechniqueComparisonTest::removeLastPage);
        ATTACKS.put("Suppression du texte invisible (Tr 3)", TechniqueComparisonTest::stripInvisibleText);
        ATTACKS.put("Arrondi des coordonnées à 0,01", TechniqueComparisonTest::roundCoordinates);
    }

    // ---- helpers ------------------------------------------------------------------------------

    private Path embedOnly(StegoTechnique t, Path in, String name) throws IOException {
        Path out = dir.resolve(name);
        try (PDDocument d = Loader.loadPDF(in.toFile())) {
            assertTrue(t.embed(d, id), t.id() + " must apply");
            d.save(out.toFile());
        }
        return out;
    }

    private boolean survives(StegoTechnique t, Path protectedPdf, Consumer<PDDocument> attack) throws IOException {
        Path attacked = dir.resolve("attacked-" + UUID.randomUUID() + ".pdf");
        try (PDDocument d = Loader.loadPDF(protectedPdf.toFile())) {
            attack.accept(d);
            d.save(attacked.toFile());
        }
        try (PDDocument d = Loader.loadPDF(attacked.toFile())) {
            return t.extract(d).equals(Optional.of(id));
        }
    }

    // ---- the comparison --------------------------------------------------------------------

    @Test
    void techniquesAreComplementary() throws Exception {
        Path in = TestPdfs.save(TestPdfs.textReport(3, 50), dir.resolve("in.pdf"));
        Path steg = embedOnly(pdfSteg, in, "steg.pdf");
        Path op = embedOnly(opac, in, "opac.pdf");

        assertTrue(survives(pdfSteg, steg, TechniqueComparisonTest::resaveStripMetadata));
        assertTrue(survives(opac, op, TechniqueComparisonTest::resaveStripMetadata));
        assertTrue(survives(pdfSteg, steg, TechniqueComparisonTest::removeLastPage));
        assertTrue(survives(opac, op, TechniqueComparisonTest::removeLastPage));

        assertTrue(survives(pdfSteg, steg, TechniqueComparisonTest::stripInvisibleText),
                "PDFSteg does not depend on invisible text");
        assertTrue(!survives(opac, op, TechniqueComparisonTest::stripInvisibleText),
                "stripping invisible text defeats OPAC");

        assertTrue(survives(opac, op, TechniqueComparisonTest::roundCoordinates),
                "OPAC does not depend on coordinate precision");
        assertTrue(!survives(pdfSteg, steg, TechniqueComparisonTest::roundCoordinates),
                "rounding coordinates defeats PDFSteg");

        // ... and with both applied (what the import does), each attack leaves one carrier.
        Path both = dir.resolve("both.pdf");
        PdfProcessor.protect(in, both, id);
        for (Consumer<PDDocument> attack : ATTACKS.values()) {
            assertTrue(survives(pdfSteg, both, attack) || survives(opac, both, attack));
        }
    }

    /** EF-T2 limit: after a (simulated) print + scan, no identifier remains → NOT_EXTRACTABLE. */
    @Test
    void printAndScanDestroysBothMarkers() throws Exception {
        Path in = TestPdfs.save(TestPdfs.textReport(3, 50), dir.resolve("in.pdf"));
        Path both = dir.resolve("both.pdf");
        PdfProcessor.protect(in, both, id);
        Path scanned = dir.resolve("scanned.pdf");
        try (PDDocument d = Loader.loadPDF(both.toFile()); PDDocument r = rasterize(d)) {
            r.save(scanned.toFile());
        }
        assertTrue(PdfProcessor.extract(scanned).found().values().stream().allMatch(Optional::isEmpty));
    }

    /** Measurements for the EF-T1 report; only with SECUREPROOF_REPORT=&lt;file&gt; (environment). */
    @Test
    void writeComparisonReport() throws Exception {
        String target = System.getProperty("secureproof.report", System.getenv("SECUREPROOF_REPORT"));
        org.junit.jupiter.api.Assumptions.assumeTrue(target != null && !target.isBlank());

        Map<String, PDDocument> corpus = new LinkedHashMap<>();
        corpus.put("Rapport texte 1 page (50 lignes)", TestPdfs.textReport(1, 50));
        corpus.put("Rapport texte 10 pages", TestPdfs.textReport(10, 50));
        corpus.put("Rapport texte 200 pages (maximum)", TestPdfs.textReport(200, 50));

        StringBuilder md = new StringBuilder();
        md.append("| Document | Technique | Porteurs | Copies | Insertion (ms) | Extraction (ms) | Taille (+octets) | PSNR p.1 (dB) | Écart max | Texte extrait identique |\n");
        md.append("|---|---|---:|---:|---:|---:|---:|---:|---:|:---:|\n");
        for (Map.Entry<String, PDDocument> e : corpus.entrySet()) {
            Path in = TestPdfs.save(e.getValue(), dir.resolve("c.pdf"));
            for (StegoTechnique t : List.of(pdfSteg, opac)) {
                warmUp(t, in);
                int carriers;
                try (PDDocument d = Loader.loadPDF(in.toFile())) {
                    carriers = t.capacity(d);
                }
                if (carriers < Payload.BITS) {
                    md.append(String.format(Locale.ROOT, "| %s | %s | %d | 0 | — | — | — | — | — | — |%n",
                            e.getKey(), t.id(), carriers));
                    continue; // not applicable: fewer carriers than the 184 bits of one copy
                }
                long t0 = System.nanoTime();
                Path out = embedOnly(t, in, "m-" + t.id() + ".pdf");
                long embedMs = (System.nanoTime() - t0) / 1_000_000;
                long t1 = System.nanoTime();
                try (PDDocument d = Loader.loadPDF(out.toFile())) {
                    assertEquals(Optional.of(id), t.extract(d));
                }
                long extractMs = (System.nanoTime() - t1) / 1_000_000;
                int maxCopies = t instanceof PdfStegTechnique ? PdfStegTechnique.MAX_COPIES : OpacTechnique.MAX_COPIES;
                int copies = Math.min(maxCopies, carriers / Payload.BITS);
                ImageDiff diff;
                boolean sameText;
                try (PDDocument a = Loader.loadPDF(in.toFile()); PDDocument b = Loader.loadPDF(out.toFile())) {
                    diff = ImageDiff.of(new PDFRenderer(a).renderImageWithDPI(0, 150), new PDFRenderer(b).renderImageWithDPI(0, 150));
                    PDFTextStripper s = new PDFTextStripper();
                    sameText = TestPdfs.lines(s.getText(a)).equals(TestPdfs.lines(s.getText(b)));
                }
                md.append(String.format(Locale.ROOT, "| %s | %s | %d | %d | %d | %d | %+d | %s | %d | %s |%n",
                        e.getKey(), t.id(), carriers, copies, embedMs, extractMs,
                        Files.size(out) - Files.size(in),
                        Double.isInfinite(diff.psnr()) ? "∞ (identique)" : String.format(Locale.ROOT, "%.1f", diff.psnr()),
                        diff.max(), sameText ? "oui" : "non"));
            }
        }

        md.append("\n| Attaque | PDFSteg seul | OPAC seul | Les deux (import) |\n|---|:---:|:---:|:---:|\n");
        Path in = TestPdfs.save(TestPdfs.textReport(3, 50), dir.resolve("r.pdf"));
        Path steg = embedOnly(pdfSteg, in, "steg.pdf");
        Path op = embedOnly(opac, in, "opac.pdf");
        Path both = dir.resolve("both.pdf");
        PdfProcessor.protect(in, both, id);
        for (Map.Entry<String, Consumer<PDDocument>> a : ATTACKS.entrySet()) {
            boolean s = survives(pdfSteg, steg, a.getValue());
            boolean o = survives(opac, op, a.getValue());
            boolean b = survives(pdfSteg, both, a.getValue()) || survives(opac, both, a.getValue());
            md.append("| ").append(a.getKey()).append(" | ").append(s ? "résiste" : "**perdu**")
                    .append(" | ").append(o ? "résiste" : "**perdu**")
                    .append(" | ").append(b ? "résiste" : "**perdu**").append(" |\n");
        }
        Path scanned = dir.resolve("scanned.pdf");
        try (PDDocument d = Loader.loadPDF(both.toFile()); PDDocument r = rasterize(d)) {
            r.save(scanned.toFile());
        }
        boolean lost = PdfProcessor.extract(scanned).found().values().stream().allMatch(Optional::isEmpty);
        md.append("| Impression + numérisation simulée (pages remplacées par leur image 150 dpi) | ")
                .append(lost ? "**perdu** | **perdu** | **perdu** |" : "résiste | résiste | résiste |").append("\n");
        Files.writeString(Path.of(target), md.toString(), StandardCharsets.UTF_8);
    }

    /** JIT and font caches warmed up first, so timings measure the technique itself. */
    private void warmUp(StegoTechnique t, Path in) throws IOException {
        try (PDDocument d = Loader.loadPDF(in.toFile())) {
            t.embed(d, UUID.randomUUID());
        }
    }
}
