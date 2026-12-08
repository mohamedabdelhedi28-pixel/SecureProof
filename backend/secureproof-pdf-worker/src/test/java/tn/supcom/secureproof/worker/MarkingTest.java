package tn.supcom.secureproof.worker;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.engine.EngineProtocol;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.*;

/** EF-12 / EF-13 / EF-T2: distribution marks (DCT watermark + QIM fingerprint). */
class MarkingTest {

    @TempDir
    Path dir;

    private static final SecureRandom RNG = new SecureRandom();
    private final UUID documentId = UUID.randomUUID();

    static MarkingKeys randomKeys() {
        byte[] a = new byte[32], b = new byte[32];
        RNG.nextBytes(a);
        RNG.nextBytes(b);
        return new MarkingKeys(a, b, RNG.nextLong());
    }

    private Path protectedReport(int pages) throws Exception {
        Path in = TestPdfs.save(TestPdfs.textReport(pages, 50), dir.resolve("in-" + UUID.randomUUID() + ".pdf"));
        Path prot = dir.resolve("prot-" + UUID.randomUUID() + ".pdf");
        PdfProcessor.protect(in, prot, documentId);
        return prot;
    }

    private Path copy(Path protectedPdf, MarkingKeys k) throws Exception {
        Path out = dir.resolve("copy-" + UUID.randomUUID() + ".pdf");
        PdfProcessor.MarkResult r = PdfProcessor.mark(protectedPdf, out, k);
        assertTrue(r.markedPages() >= 1);
        return out;
    }

    private static CarrierLayer.Score score(Path pdf, MarkingKeys k) throws Exception {
        return PdfProcessor.detect(pdf, List.of(k)).scores().getFirst();
    }

    private static boolean watermarkFound(CarrierLayer.Score s) {
        return s.z() >= CarrierLayer.WM_THRESHOLD;
    }

    private static boolean fingerprintFound(CarrierLayer.Score s) {
        return s.agreement() >= 56; // P(>= 56/64 by chance) < 1e-10
    }

    @Test
    void copyCarriesItsOwnMarks_andNotAnotherRecipients() throws Exception {
        Path prot = protectedReport(3);
        MarkingKeys alice = randomKeys(), bob = randomKeys();
        Path a = copy(prot, alice);
        Path b = copy(prot, bob);

        CarrierLayer.Score aa = score(a, alice);
        assertTrue(watermarkFound(aa), "z=" + aa.z());
        assertEquals(EngineProtocol.FINGERPRINT_BITS, aa.agreement());

        CarrierLayer.Score ab = score(a, bob);
        assertFalse(watermarkFound(ab), "z=" + ab.z());
        assertFalse(fingerprintFound(ab), "agreement=" + ab.agreement());
        assertTrue(watermarkFound(score(b, bob)));
        assertFalse(watermarkFound(score(b, alice)));
        assertNotEquals(-1, Files.mismatch(a, b), "each recipient gets a different file");
    }

    @Test
    void unmarkedDocumentMatchesNoCandidate() throws Exception {
        Path prot = protectedReport(2);
        PdfProcessor.DetectResult r = PdfProcessor.detect(prot, List.of(randomKeys(), randomKeys()));
        assertEquals(0, r.images());
        r.scores().forEach(s -> assertFalse(watermarkFound(s) || fingerprintFound(s)));
    }

    @Test
    void markingKeepsTheHiddenDocumentIdentifier() throws Exception {
        Path c = copy(protectedReport(3), randomKeys());
        PdfProcessor.ExtractResult r = PdfProcessor.extract(c);
        r.found().values().forEach(o -> assertEquals(Optional.of(documentId), o));
    }

    @Test
    void markingIsInvisible_andKeepsTheText() throws Exception {
        Path prot = protectedReport(2);
        Path c = copy(prot, randomKeys());
        try (PDDocument a = Loader.loadPDF(prot.toFile()); PDDocument b = Loader.loadPDF(c.toFile())) {
            for (int p = 0; p < a.getNumberOfPages(); p++) {
                ImageDiff d = ImageDiff.of(new PDFRenderer(a).renderImageWithDPI(p, 150), new PDFRenderer(b).renderImageWithDPI(p, 150));
                assertEquals(0, d.max(), "page " + (p + 1) + ": " + d);
            }
            PDFTextStripper s = new PDFTextStripper();
            assertEquals(TestPdfs.lines(s.getText(a)), TestPdfs.lines(s.getText(b)));
        }
    }

    @Test
    void layerIsSpreadOverPages() {
        assertEquals(List.of(0), CarrierLayer.markedPages(1));
        assertEquals(List.of(0, 1, 2), CarrierLayer.markedPages(3));
        assertEquals(List.of(0, 66, 133, 199), CarrierLayer.markedPages(200));
    }

    // ---- attacks (EF-T2) ----------------------------------------------------------------------

    /** Applies {@code change} to every image XObject of every page, then saves. */
    static Path transformImages(Path in, Path out, BiFunction<PDDocument, BufferedImage, PDImageXObject> change) throws IOException {
        try (PDDocument d = Loader.loadPDF(in.toFile())) {
            Map<Object, PDImageXObject> done = new java.util.IdentityHashMap<>();
            for (PDPage page : d.getPages()) {
                PDResources res = page.getResources();
                for (COSName n : res.getXObjectNames()) {
                    if (!(res.getXObject(n) instanceof PDImageXObject img)) continue;
                    PDImageXObject repl = done.get(img.getCOSObject());
                    if (repl == null) {
                        repl = change.apply(d, img.getImage());
                        done.put(img.getCOSObject(), repl);
                    }
                    if (repl == null) res.getCOSObject().getCOSDictionary(COSName.XOBJECT).removeItem(n);
                    else res.put(n, repl);
                }
            }
            d.save(out.toFile());
        }
        return out;
    }

    static PDImageXObject jpeg(PDDocument d, BufferedImage img, float quality) {
        try {
            return JPEGFactory.createFromImage(d, img, quality);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static BufferedImage scale(BufferedImage src, double factor) {
        int w = Math.max(8, (int) Math.round(src.getWidth() * factor));
        int h = Math.max(8, (int) Math.round(src.getHeight() * factor));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    interface Attack {
        Path apply(Path in, Path out) throws Exception;
    }

    static final Map<String, Attack> ATTACKS = new LinkedHashMap<>();
    static {
        ATTACKS.put("Ré-enregistrement complet + métadonnées supprimées", (in, out) -> {
            try (PDDocument d = Loader.loadPDF(in.toFile())) {
                d.setDocumentInformation(new PDDocumentInformation());
                d.getDocumentCatalog().setMetadata(null);
                d.save(out.toFile());
            }
            return out;
        });
        ATTACKS.put("Recompression JPEG des images, qualité 75", (in, out) -> transformImages(in, out, (d, i) -> jpeg(d, i, 0.75f)));
        ATTACKS.put("Recompression JPEG des images, qualité 50", (in, out) -> transformImages(in, out, (d, i) -> jpeg(d, i, 0.5f)));
        ATTACKS.put("Recompression JPEG des images, qualité 25", (in, out) -> transformImages(in, out, (d, i) -> jpeg(d, i, 0.25f)));
        ATTACKS.put("Sous-échantillonnage des images ×0,5 (+ JPEG 75)", (in, out) -> transformImages(in, out, (d, i) -> jpeg(d, scale(i, 0.5), 0.75f)));
        ATTACKS.put("Suppression des pages 1 et 2", (in, out) -> {
            try (PDDocument d = Loader.loadPDF(in.toFile())) {
                d.removePage(0);
                d.removePage(0);
                d.save(out.toFile());
            }
            return out;
        });
        ATTACKS.put("Suppression des images", (in, out) -> transformImages(in, out, (d, i) -> null));
        ATTACKS.put("Impression + numérisation simulée (pages remplacées par leur image 150 dpi)", (in, out) -> {
            try (PDDocument d = Loader.loadPDF(in.toFile()); PDDocument r = TechniqueComparisonTest.rasterize(d)) {
                r.save(out.toFile());
            }
            return out;
        });
    }

    /** Detection rates over several distributions, for the report and the assertions. */
    record Rates(double watermark, double fingerprint, double document) {}

    private Rates rates(Attack attack, int samples) throws Exception {
        Path prot = protectedReport(5);
        int wm = 0, fp = 0, doc = 0;
        for (int i = 0; i < samples; i++) {
            MarkingKeys k = randomKeys();
            Path attacked = attack.apply(copy(prot, k), dir.resolve("att-" + UUID.randomUUID() + ".pdf"));
            CarrierLayer.Score s = score(attacked, k);
            if (watermarkFound(s)) wm++;
            if (fingerprintFound(s)) fp++;
            if (PdfProcessor.extract(attacked).found().values().stream().anyMatch(o -> o.equals(Optional.of(documentId)))) doc++;
        }
        return new Rates(wm / (double) samples, fp / (double) samples, doc / (double) samples);
    }

    @Test
    void robustToRecompressionAndConversion_target80Percent() throws Exception {
        for (String name : List.of("Ré-enregistrement complet + métadonnées supprimées",
                "Recompression JPEG des images, qualité 75", "Recompression JPEG des images, qualité 50",
                "Sous-échantillonnage des images ×0,5 (+ JPEG 75)", "Suppression des pages 1 et 2")) {
            Rates r = rates(ATTACKS.get(name), 5);
            assertTrue(r.watermark() >= 0.8, name + ": " + r);
            assertTrue(r.fingerprint() >= 0.8, name + ": " + r);
        }
    }

    @Test
    void removingImagesOrRasterizingDefeatsTheMarks_butNeverFramesSomeoneElse() throws Exception {
        for (String name : List.of("Suppression des images", "Impression + numérisation simulée (pages remplacées par leur image 150 dpi)")) {
            Rates r = rates(ATTACKS.get(name), 2);
            assertEquals(0, r.watermark(), name);
            assertEquals(0, r.fingerprint(), name);
        }
    }

    /** Two recipients average their copies' layers to blur the marks: both are still found. */
    @Test
    void averagingCollusionRevealsBothColluders() throws Exception {
        Path prot = protectedReport(3);
        MarkingKeys a = randomKeys(), b = randomKeys();
        BufferedImage ia = CarrierLayer.buildCarrier(a), ib = CarrierLayer.buildCarrier(b);
        BufferedImage avg = new BufferedImage(ia.getWidth(), ia.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < ia.getHeight(); y++) {
            for (int x = 0; x < ia.getWidth(); x++) {
                avg.getRaster().setSample(x, y, 0,
                        (ia.getRaster().getSample(x, y, 0) + ib.getRaster().getSample(x, y, 0) + 1) / 2);
            }
        }
        Path colluded = transformImages(copy(prot, a), dir.resolve("colluded.pdf"), (d, i) -> jpeg(d, avg, 0.9f));
        assertTrue(watermarkFound(score(colluded, a)));
        assertTrue(watermarkFound(score(colluded, b)));
        assertFalse(watermarkFound(score(colluded, randomKeys())));
    }

    /** Measurements for the EF-T2 report; only with SECUREPROOF_REPORT_MARKS=&lt;file&gt;. */
    @Test
    void writeMarkingReport() throws Exception {
        String target = System.getenv("SECUREPROOF_REPORT_MARKS");
        org.junit.jupiter.api.Assumptions.assumeTrue(target != null && !target.isBlank());
        int samples = 20;
        StringBuilder md = new StringBuilder("| Transformation | Watermark DCT détecté | Fingerprint QIM retrouvé | UUID (stéganographie) retrouvé |\n|---|---:|---:|---:|\n");
        for (Map.Entry<String, Attack> e : ATTACKS.entrySet()) {
            Rates r = rates(e.getValue(), samples);
            md.append(String.format(Locale.ROOT, "| %s | %d %% | %d %% | %d %% |%n", e.getKey(),
                    Math.round(r.watermark() * 100), Math.round(r.fingerprint() * 100), Math.round(r.document() * 100)));
        }
        // false alarms: wrong candidates against marked copies
        Path prot = protectedReport(5);
        Path c = copy(prot, randomKeys());
        int alarms = 0, trials = 200;
        double maxZ = Double.NEGATIVE_INFINITY;
        int maxAgree = 0;
        List<MarkingKeys> wrong = new ArrayList<>();
        for (int i = 0; i < trials; i++) wrong.add(randomKeys());
        for (int i = 0; i < trials; i += EngineProtocol.MAX_CANDIDATES) {
            for (CarrierLayer.Score s : PdfProcessor.detect(c, wrong.subList(i, Math.min(trials, i + EngineProtocol.MAX_CANDIDATES))).scores()) {
                if (watermarkFound(s) || fingerprintFound(s)) alarms++;
                maxZ = Math.max(maxZ, s.z());
                maxAgree = Math.max(maxAgree, s.agreement());
            }
        }
        long t0 = System.nanoTime();
        Path timed = copy(prot, randomKeys());
        long markMs = (System.nanoTime() - t0) / 1_000_000;
        md.append(String.format(Locale.ROOT, "%nFausses alarmes : %d sur %d mauvais candidats (z max %.1f, seuil %.1f ; accord max %d/64, seuil 56/64).%n",
                alarms, trials, maxZ, CarrierLayer.WM_THRESHOLD, maxAgree));
        md.append(String.format(Locale.ROOT, "Marquage d'une copie (5 pages) : %d ms ; taille ajoutée : %+d octets.%n",
                markMs, Files.size(timed) - Files.size(prot)));
        Files.writeString(Path.of(target), md.toString(), StandardCharsets.UTF_8);
    }
}
