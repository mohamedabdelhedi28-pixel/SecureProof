package tn.supcom.secureproof.worker;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import tn.supcom.secureproof.engine.EngineProtocol;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.io.IOException;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Distribution marks (EF-12, EF-13), carried by an invisible graphic layer — the option
 * "couche graphique intégrée au PDF" of the cahier des charges §2.2.4: text PDFs have no
 * image region to mark.
 *
 * <h2>Carrier</h2>
 * A {@value #WIDTH}x{@value #HEIGHT} grayscale image, stored JPEG (DCTDecode), drawn over the
 * whole page with opacity 0: the rendering is unchanged (measured pixel-identical). It is drawn
 * full-page on purpose: at about 30 dpi effective, PDF optimisers have no reason to downsample
 * it. It is placed on up to {@value #MAX_MARKED_PAGES} pages spread through the document
 * (first, last and in between), so removing pages does not remove every copy.
 *
 * <h2>Watermark — DCT spread spectrum (EF-12)</h2>
 * In each 8x8 block, the coefficients of {@link #WM_BAND} (middle frequencies that JPEG
 * quality 50 still keeps) are set to ±{@value #ALPHA} following a pseudo-random ±1 pattern drawn from the
 * distribution's watermark seed. Detection correlates the coefficients of a suspect image with
 * the pattern of a candidate distribution: under the "not this distribution" hypothesis the
 * normalised score z follows N(0,1), so z &ge; 6 means a false alarm probability around 1e-9.
 *
 * <h2>Fingerprint — QIM (EF-13)</h2>
 * The 64 fingerprint bits are written with dither-modulation QIM (step {@value #DELTA}) on the
 * coefficients of {@link #FP_BAND}, at positions given by a pseudo-random permutation and with
 * pseudo-random dithers, both drawn from the distribution's fingerprint seed: about 110
 * repetitions per bit and per image. Without the seed, positions and dithers are unknown.
 *
 * Any image of a suspect PDF is resampled to the carrier size before analysis, so a carrier
 * recompressed or downsampled by an optimiser is still analysed.
 */
final class CarrierLayer {

    static final int WIDTH = 256;
    static final int HEIGHT = 352;
    static final int MAX_MARKED_PAGES = 4;
    static final double ALPHA = 20;
    static final double DELTA = 64;
    static final float JPEG_QUALITY = 0.9f;
    /** Detection scans at most this many images, each at most this many pixels. */
    static final int MAX_IMAGES = 32;
    static final long MAX_IMAGE_PIXELS = 16_000_000L;
    /** z-score above which a watermark is considered present (also used by WildFly). */
    static final double WM_THRESHOLD = 6.0;

    /**
     * (v, u) coefficient positions. QIM reads absolute amplitudes, so the fingerprint takes the
     * lowest frequencies, which downsampling and JPEG barely attenuate; the spread-spectrum
     * correlation only needs the sign pattern and tolerates the attenuation of the next band.
     */
    static final int[][] FP_BAND = {{0, 1}, {1, 0}, {1, 1}, {0, 2}, {2, 0}};
    static final int[][] WM_BAND = {{1, 2}, {2, 1}, {0, 3}, {3, 0}, {2, 2}, {1, 3}, {3, 1}};

    private static final int BLOCKS = (WIDTH / 8) * (HEIGHT / 8);
    private static final int WM_SLOTS = BLOCKS * WM_BAND.length;
    private static final int FP_SLOTS = BLOCKS * FP_BAND.length;
    private static final int BITS = EngineProtocol.FINGERPRINT_BITS;

    private CarrierLayer() {}

    // ---- keyed patterns -----------------------------------------------------------------

    /** ±1 per watermark slot. */
    private static byte[] wmPattern(MarkingKeys k) {
        Drbg r = new Drbg(k.wmSeed(), "wm");
        byte[] w = new byte[WM_SLOTS];
        for (int i = 0; i < WM_SLOTS; i++) w[i] = (byte) (r.nextBoolean() ? 1 : -1);
        return w;
    }

    /** For each fingerprint slot: the bit index it carries and its dither. */
    private record FpLayout(int[] bitOf, double[] dither) {}

    private static FpLayout fpLayout(MarkingKeys k) {
        Drbg r = new Drbg(k.fpSeed(), "fp");
        int[] perm = new int[FP_SLOTS];
        for (int i = 0; i < FP_SLOTS; i++) perm[i] = i;
        for (int i = FP_SLOTS - 1; i > 0; i--) {
            int j = r.nextInt(i + 1);
            int t = perm[i];
            perm[i] = perm[j];
            perm[j] = t;
        }
        int[] bitOf = new int[FP_SLOTS];
        for (int t = 0; t < FP_SLOTS; t++) bitOf[perm[t]] = t % BITS;
        double[] dither = new double[FP_SLOTS];
        for (int i = 0; i < FP_SLOTS; i++) dither[i] = r.nextDouble() * DELTA;
        return new FpLayout(bitOf, dither);
    }

    private static boolean bit(long fingerprint, int i) {
        return ((fingerprint >>> (BITS - 1 - i)) & 1) == 1;
    }

    /** Distance from c to the lattice {offset + k·Δ}. */
    private static double latticeDistance(double c, double offset) {
        double r = (c - offset) / DELTA;
        return Math.abs(r - Math.rint(r)) * DELTA;
    }

    // ---- embedding ------------------------------------------------------------------------

    static BufferedImage buildCarrier(MarkingKeys k) {
        byte[] w = wmPattern(k);
        FpLayout fp = fpLayout(k);
        double[][] img = new double[HEIGHT][WIDTH];
        double[][] coef = new double[8][8];
        int block = 0;
        for (int by = 0; by < HEIGHT; by += 8) {
            for (int bx = 0; bx < WIDTH; bx += 8, block++) {
                for (double[] row : coef) java.util.Arrays.fill(row, 0);
                coef[0][0] = 128 * 8; // flat mid-grey: DC of an orthonormal 8x8 DCT is 8 x mean
                for (int j = 0; j < WM_BAND.length; j++) {
                    coef[WM_BAND[j][0]][WM_BAND[j][1]] = ALPHA * w[block * WM_BAND.length + j];
                }
                for (int j = 0; j < FP_BAND.length; j++) {
                    int slot = block * FP_BAND.length + j;
                    double offset = fp.dither()[slot] + (bit(k.fingerprint(), fp.bitOf()[slot]) ? DELTA / 2 : 0);
                    // nearest lattice point to 0 (the flat carrier has no other content)
                    coef[FP_BAND[j][0]][FP_BAND[j][1]] = offset - DELTA * Math.rint(offset / DELTA);
                }
                Dct8.inverse(coef, img, bx, by);
            }
        }
        BufferedImage out = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_BYTE_GRAY);
        WritableRaster raster = out.getRaster();
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                raster.setSample(x, y, 0, (int) Math.max(0, Math.min(255, Math.round(img[y][x]))));
            }
        }
        return out;
    }

    /** Pages that receive the layer: spread through the document. */
    static List<Integer> markedPages(int pages) {
        Set<Integer> idx = new LinkedHashSet<>();
        if (pages <= MAX_MARKED_PAGES) {
            for (int i = 0; i < pages; i++) idx.add(i);
        } else {
            for (int i = 0; i < MAX_MARKED_PAGES; i++) idx.add((int) Math.round(i * (pages - 1) / (double) (MAX_MARKED_PAGES - 1)));
        }
        return new ArrayList<>(idx);
    }

    /** @return number of pages marked */
    static int embed(PDDocument doc, MarkingKeys k) throws IOException {
        PDImageXObject image = JPEGFactory.createFromImage(doc, buildCarrier(k), JPEG_QUALITY);
        PDExtendedGraphicsState invisible = new PDExtendedGraphicsState();
        invisible.setNonStrokingAlphaConstant(0f);
        invisible.setStrokingAlphaConstant(0f);
        List<Integer> pages = markedPages(doc.getNumberOfPages());
        for (int p : pages) {
            PDPage page = doc.getPage(p);
            PDRectangle box = page.getMediaBox();
            try (PDPageContentStream cs = new PDPageContentStream(doc, page,
                    PDPageContentStream.AppendMode.APPEND, true, true)) {
                cs.saveGraphicsState();
                cs.setGraphicsStateParameters(invisible);
                cs.drawImage(image, box.getLowerLeftX(), box.getLowerLeftY(), box.getWidth(), box.getHeight());
                cs.restoreGraphicsState();
            }
        }
        return pages.size();
    }

    // ---- detection ------------------------------------------------------------------------

    /**
     * @param z         best watermark score over the images (≈ N(0,1) when absent)
     * @param agreement fingerprint bits matching the candidate (≈ 32 when absent)
     */
    record Score(double z, int agreement) {}

    /** Coefficients of one analysed image. */
    record Coefficients(double[] wm, double[] fp) {}

    static List<Coefficients> analyse(PDDocument doc) throws IOException {
        Set<Object> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        List<Coefficients> out = new ArrayList<>();
        for (PDPage page : doc.getPages()) {
            PDResources res = page.getResources();
            if (res == null) continue;
            for (COSName name : res.getXObjectNames()) {
                if (out.size() >= MAX_IMAGES) return out;
                PDXObject x;
                try {
                    x = res.getXObject(name);
                } catch (IOException e) {
                    continue;
                }
                if (!(x instanceof PDImageXObject img) || !seen.add(img.getCOSObject())) continue;
                if ((long) img.getWidth() * img.getHeight() > MAX_IMAGE_PIXELS || img.getWidth() < 8 || img.getHeight() < 8) continue;
                BufferedImage bi;
                try {
                    bi = img.getImage();
                } catch (IOException | RuntimeException e) {
                    continue;
                }
                if (bi != null) out.add(coefficients(bi));
            }
        }
        return out;
    }

    private static Coefficients coefficients(BufferedImage src) {
        BufferedImage g = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D gr = g.createGraphics();
        gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        gr.drawImage(src, 0, 0, WIDTH, HEIGHT, null);
        gr.dispose();
        double[][] img = new double[HEIGHT][WIDTH];
        var raster = g.getRaster();
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) img[y][x] = raster.getSample(x, y, 0);
        double[] wm = new double[WM_SLOTS];
        double[] fp = new double[FP_SLOTS];
        double[][] coef = new double[8][8];
        int block = 0;
        for (int by = 0; by < HEIGHT; by += 8) {
            for (int bx = 0; bx < WIDTH; bx += 8, block++) {
                Dct8.forward(img, bx, by, coef);
                for (int j = 0; j < WM_BAND.length; j++) wm[block * WM_BAND.length + j] = coef[WM_BAND[j][0]][WM_BAND[j][1]];
                for (int j = 0; j < FP_BAND.length; j++) fp[block * FP_BAND.length + j] = coef[FP_BAND[j][0]][FP_BAND[j][1]];
            }
        }
        return new Coefficients(wm, fp);
    }

    static List<Score> score(List<Coefficients> images, List<MarkingKeys> candidates) {
        List<Score> out = new ArrayList<>();
        for (MarkingKeys k : candidates) {
            byte[] w = wmPattern(k);
            double best = 0;
            double[] zs = new double[images.size()];
            for (int i = 0; i < images.size(); i++) {
                double[] c = images.get(i).wm();
                double num = 0, den = 0;
                for (int s = 0; s < WM_SLOTS; s++) {
                    num += c[s] * w[s];
                    den += c[s] * c[s];
                }
                zs[i] = den == 0 ? 0 : num / Math.sqrt(den);
                best = i == 0 ? zs[i] : Math.max(best, zs[i]);
            }
            // fingerprint: soft votes from the images that carry this watermark (all if none)
            FpLayout fp = fpLayout(k);
            double[] votes = new double[BITS];
            boolean anyCarrier = false;
            for (double z : zs) anyCarrier |= z >= WM_THRESHOLD;
            for (int i = 0; i < images.size(); i++) {
                if (anyCarrier && zs[i] < WM_THRESHOLD) continue;
                double[] c = images.get(i).fp();
                for (int s = 0; s < FP_SLOTS; s++) {
                    double d0 = latticeDistance(c[s], fp.dither()[s]);
                    double d1 = latticeDistance(c[s], fp.dither()[s] + DELTA / 2);
                    votes[fp.bitOf()[s]] += d0 - d1; // > 0: closer to the "1" lattice
                }
            }
            int agreement = 0;
            if (!images.isEmpty()) {
                for (int b = 0; b < BITS; b++) {
                    if ((votes[b] > 0) == bit(k.fingerprint(), b) && votes[b] != 0) agreement++;
                }
            }
            out.add(new Score(best, agreement));
        }
        return out;
    }
}
