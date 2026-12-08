package tn.supcom.secureproof.api.engine;

import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PDF engine as seen by the application. The production implementation,
 * {@link ProcessPdfEngine}, runs every operation in an isolated worker process (SEC-DOC-09).
 *
 * Both operations may throw {@link Rejected} (the PDF is refused: dangerous, malformed,
 * too large, too slow), {@link Busy} (SEC-RES-02 queue full) or {@link Failure}.
 */
public interface PdfEngine {

    /** Validates the PDF and hides {@code embeddedId} in it. */
    Protected protect(byte[] pdf, UUID embeddedId);

    /** Validates the PDF and extracts the hidden identifier(s), technique by technique. */
    Extracted extract(byte[] pdf);

    /**
     * Adds the distribution marks (DCT watermark + QIM fingerprint, EF-12/EF-13) to an already
     * protected PDF. The worker re-reads its output and fails unless both marks and the hidden
     * document identifier are found in it.
     */
    Marked mark(byte[] pdf, MarkingKeys keys);

    /**
     * Scores a suspect PDF against candidate distributions (at most
     * {@link tn.supcom.secureproof.engine.EngineProtocol#MAX_CANDIDATES}).
     * @return one score per candidate, in the same order
     */
    Detected detect(byte[] pdf, List<MarkingKeys> candidates);

    /** @param techniques never empty: at least one technique carries the identifier */
    record Protected(byte[] pdf, int pages, Set<Technique> techniques) {}

    /** @param ids only the techniques that found a valid identifier (possibly empty) */
    record Extracted(int pages, Map<Technique, UUID> ids) {}

    record Marked(byte[] pdf, int pages, int markedPages) {}

    /** @param images number of images analysed in the suspect PDF */
    record Detected(int pages, int images, List<Score> scores) {
        public Detected {
            scores = List.copyOf(scores);
        }
    }

    /**
     * @param z         watermark correlation (≈ N(0,1) when the candidate's mark is absent)
     * @param agreement fingerprint bits equal to the candidate's (≈ 32/64 when absent)
     */
    record Score(double z, int agreement) {
        /** z ≥ 6: false alarm probability ≈ 1e-9 per candidate. */
        public static final double WATERMARK_THRESHOLD = 6.0;
        /** ≥ 56/64 bits: chance agreement probability &lt; 1e-10 per candidate. */
        public static final int FINGERPRINT_THRESHOLD = 56;

        public boolean watermark() {
            return z >= WATERMARK_THRESHOLD;
        }

        public boolean fingerprint() {
            return agreement >= FINGERPRINT_THRESHOLD;
        }
    }

    final class Rejected extends RuntimeException {
        private final Rejection reason;

        public Rejected(Rejection reason) {
            super(reason.name(), null, false, false);
            this.reason = reason;
        }

        public Rejection reason() {
            return reason;
        }
    }

    final class Busy extends RuntimeException {
        public Busy() {
            super("PDF engine busy", null, false, false);
        }
    }

    final class Failure extends RuntimeException {
        public Failure(String message) {
            super(message);
        }

        public Failure(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
