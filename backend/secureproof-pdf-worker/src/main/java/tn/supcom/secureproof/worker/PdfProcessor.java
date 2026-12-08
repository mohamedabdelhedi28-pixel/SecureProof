package tn.supcom.secureproof.worker;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Protect / extract operations, independent of the process wrapper (unit-testable). */
public final class PdfProcessor {

    /** Applied in this order. OPAC adds no PDFSteg carrier, PDFSteg moves glyphs by &lt; 0.001 unit. */
    static final List<StegoTechnique> TECHNIQUES = List.of(new PdfStegTechnique(), new OpacTechnique());

    public static final class RejectedException extends Exception {
        public final Rejection reason;

        RejectedException(Rejection reason) {
            super(reason.name(), null, false, false);
            this.reason = reason;
        }
    }

    public record ProtectResult(int pages, Map<Technique, Boolean> applied) {}

    public record ExtractResult(int pages, Map<Technique, Optional<UUID>> found) {}

    public record MarkResult(int pages, int markedPages) {}

    public record DetectResult(int pages, int images, List<CarrierLayer.Score> scores) {}

    private PdfProcessor() {}

    /**
     * Loads an untrusted PDF. Decoded stream data is cached in temporary FILES, not on the
     * heap (memory bound of SEC-DOC-04); the temp directory is the job's own directory.
     */
    static PDDocument load(Path file) throws RejectedException {
        try {
            return Loader.loadPDF(file.toFile(), "", null, null, IOUtils.createTempFileOnlyStreamCache());
        } catch (InvalidPasswordException e) {
            throw new RejectedException(Rejection.ENCRYPTED);
        } catch (IOException | RuntimeException e) {
            throw new RejectedException(Rejection.MALFORMED);
        }
    }

    static void requireSafe(PDDocument doc) throws RejectedException {
        Optional<Rejection> r = PdfSafetyValidator.check(doc);
        if (r.isPresent()) throw new RejectedException(r.get());
    }

    public static ProtectResult protect(Path in, Path out, UUID id) throws RejectedException, IOException {
        Map<Technique, Boolean> applied = new EnumMap<>(Technique.class);
        int pages;
        try (PDDocument doc = load(in)) {
            requireSafe(doc);
            pages = doc.getNumberOfPages();
            for (StegoTechnique t : TECHNIQUES) {
                applied.put(t.id(), safeEmbed(t, doc, id));
            }
            if (!applied.containsValue(true)) throw new RejectedException(Rejection.NO_CAPACITY);
            doc.save(out.toFile());
        }
        // Self-check: a technique only counts as applied if the SAVED file gives the id back.
        try (PDDocument saved = load(out)) {
            for (StegoTechnique t : TECHNIQUES) {
                if (applied.get(t.id()) && !id.equals(t.extract(saved).orElse(null))) {
                    applied.put(t.id(), false);
                }
            }
        }
        if (!applied.containsValue(true)) throw new RejectedException(Rejection.NO_CAPACITY);
        return new ProtectResult(pages, applied);
    }

    public static ExtractResult extract(Path in) throws RejectedException, IOException {
        try (PDDocument doc = load(in)) {
            requireSafe(doc); // documents under investigation are just as untrusted (SEC-DOC-05)
            Map<Technique, Optional<UUID>> found = new EnumMap<>(Technique.class);
            for (StegoTechnique t : TECHNIQUES) {
                found.put(t.id(), safeExtract(t, doc));
            }
            return new ExtractResult(doc.getNumberOfPages(), found);
        }
    }

    /** A technique that chokes on an unusual document is "not applicable", not a crash. */
    private static boolean safeEmbed(StegoTechnique t, PDDocument doc, UUID id) {
        try {
            return t.embed(doc, id);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static Optional<UUID> safeExtract(StegoTechnique t, PDDocument doc) {
        try {
            return t.extract(doc);
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * Distribution copy (EF-12/13): adds the marking layer to an already protected PDF.
     * Self-check on the saved file: the hidden document identifier is unchanged and this
     * distribution's watermark and full fingerprint are found again.
     */
    public static MarkResult mark(Path in, Path out, MarkingKeys keys) throws RejectedException, IOException {
        Map<Technique, Optional<UUID>> before;
        int pages;
        int marked;
        try (PDDocument doc = load(in)) {
            requireSafe(doc);
            pages = doc.getNumberOfPages();
            before = extractAll(doc);
            marked = CarrierLayer.embed(doc, keys);
            doc.save(out.toFile());
        }
        try (PDDocument saved = load(out)) {
            if (!extractAll(saved).equals(before)) {
                throw new IllegalStateException("marking changed the hidden document identifier");
            }
            CarrierLayer.Score s = CarrierLayer.score(CarrierLayer.analyse(saved), List.of(keys)).getFirst();
            if (s.z() < CarrierLayer.WM_THRESHOLD || s.agreement() != tn.supcom.secureproof.engine.EngineProtocol.FINGERPRINT_BITS) {
                throw new IllegalStateException("marks not recoverable from the copy");
            }
        }
        return new MarkResult(pages, marked);
    }

    /** Scores of candidate distributions against a suspect PDF (validated like any input). */
    public static DetectResult detect(Path in, List<MarkingKeys> candidates) throws RejectedException, IOException {
        try (PDDocument doc = load(in)) {
            requireSafe(doc);
            List<CarrierLayer.Coefficients> images = CarrierLayer.analyse(doc);
            return new DetectResult(doc.getNumberOfPages(), images.size(), CarrierLayer.score(images, candidates));
        }
    }

    private static Map<Technique, Optional<UUID>> extractAll(PDDocument doc) {
        Map<Technique, Optional<UUID>> found = new EnumMap<>(Technique.class);
        for (StegoTechnique t : TECHNIQUES) found.put(t.id(), safeExtract(t, doc));
        return found;
    }
}
