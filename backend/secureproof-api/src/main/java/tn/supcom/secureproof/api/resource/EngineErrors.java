package tn.supcom.secureproof.api.resource;

import tn.supcom.secureproof.api.engine.PdfEngine;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;

/** Maps PDF engine errors to HTTP problems, and records them in the audit log. */
final class EngineErrors {

    /** Suggested delay before retrying when the engine queue is full. */
    static final long RETRY_AFTER_SECONDS = 30;

    private EngineErrors() {}

    /** @return the exception to throw */
    static RuntimeException handle(RuntimeException e, ChainedAuditService audit, AuditEventType type,
                                   AuditContext ctx, String what) {
        if (e instanceof PdfEngine.Rejected r) {
            audit.record(type, ctx, "FAILURE", what + " refused: " + r.reason());
            return ProblemException.unprocessable("pdf-rejected",
                    "The PDF was refused (" + r.reason() + "): " + describe(r.reason()));
        }
        if (e instanceof PdfEngine.Busy) {
            audit.record(AuditEventType.RATE_LIMITED, ctx, "FAILURE", what + ": PDF engine queue full");
            return ProblemException.serviceUnavailable("The PDF engine is busy. Retry later.", RETRY_AFTER_SECONDS);
        }
        audit.record(type, ctx, "FAILURE", what + ": PDF engine failure");
        return e; // generic 500, no internal detail
    }

    /** Messages safe to show: they describe the document, never the server. */
    static String describe(Rejection reason) {
        return switch (reason) {
            case MALFORMED -> "the file is not a valid PDF document";
            case ENCRYPTED -> "encrypted or password-protected PDFs are not accepted";
            case TOO_MANY_PAGES -> "the document has more than 200 pages";
            case TOO_COMPLEX -> "the document structure is too complex";
            case JAVASCRIPT -> "the document contains JavaScript";
            case EMBEDDED_FILE -> "the document contains embedded files";
            case LAUNCH_ACTION -> "the document contains an action that launches a program";
            case FORBIDDEN_ACTION -> "the document contains a forbidden active action";
            case XFA_FORM -> "XFA forms are not accepted";
            case NO_CAPACITY -> "the document has too little text or vector content to carry the protection";
            case TIMEOUT -> "processing the document took too long";
        };
    }
}
