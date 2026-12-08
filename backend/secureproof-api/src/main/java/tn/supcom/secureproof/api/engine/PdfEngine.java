package tn.supcom.secureproof.api.engine;

import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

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

    /** @param techniques never empty: at least one technique carries the identifier */
    record Protected(byte[] pdf, int pages, Set<Technique> techniques) {}

    /** @param ids only the techniques that found a valid identifier (possibly empty) */
    record Extracted(int pages, Map<Technique, UUID> ids) {}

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
