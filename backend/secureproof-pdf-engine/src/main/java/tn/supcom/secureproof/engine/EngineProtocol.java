package tn.supcom.secureproof.engine;

import java.util.regex.Pattern;

/**
 * Contract between WildFly and the isolated PDF worker process (SEC-DOC-09).
 *
 * <pre>
 *   java ... -jar secureproof-pdf-worker.jar protect &lt;workdir&gt; &lt;uuid&gt;
 *   java ... -jar secureproof-pdf-worker.jar extract &lt;workdir&gt;
 * </pre>
 * The worker reads {@code <workdir>/in.pdf}, writes {@code <workdir>/out.pdf} (protect) and
 * prints {@code key=value} lines on stdout. WildFly treats this output as untrusted: only
 * known keys with values matching {@link #VALUE} are accepted.
 *
 * The worker never receives a key or a secret: HMACs are computed in WildFly.
 */
public final class EngineProtocol {

    public static final String OP_PROTECT = "protect";
    public static final String OP_EXTRACT = "extract";

    public static final String INPUT_FILE = "in.pdf";
    public static final String OUTPUT_FILE = "out.pdf";

    public static final String KEY_STATUS = "status";
    public static final String KEY_REASON = "reason";
    public static final String KEY_PAGES = "pages";
    /** Followed by a technique name: technique.PDFSTEG=APPLIED / NOT_APPLICABLE / &lt;uuid&gt; / NONE */
    public static final String KEY_TECHNIQUE_PREFIX = "technique.";

    public static final String TECHNIQUE_APPLIED = "APPLIED";
    public static final String TECHNIQUE_NOT_APPLICABLE = "NOT_APPLICABLE";
    public static final String TECHNIQUE_NONE = "NONE";

    /** Every value the worker may legitimately print. */
    public static final Pattern VALUE = Pattern.compile("[A-Za-z0-9_-]{1,40}");
    public static final Pattern UUID_VALUE =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");

    /** Exit codes. */
    public static final int EXIT_OK = 0;
    public static final int EXIT_REJECTED = 2;
    public static final int EXIT_ERROR = 3;

    public enum Status { OK, REJECTED, ERROR }

    /** Steganographic techniques of EF-06 / EF-T1. */
    public enum Technique {
        /** Imperceptible changes of numeric operands of content-stream operators. */
        PDFSTEG,
        /** Invisible characters superposed on visible ones, bits in a typographic parameter. */
        OPAC
    }

    /** Why a PDF is refused (SEC-DOC-01 to 03). Safe to show to the user. */
    public enum Rejection {
        MALFORMED,
        ENCRYPTED,
        TOO_MANY_PAGES,
        TOO_COMPLEX,
        JAVASCRIPT,
        EMBEDDED_FILE,
        LAUNCH_ACTION,
        FORBIDDEN_ACTION,
        XFA_FORM,
        /** Protect only: neither technique can hide the identifier in this PDF. */
        NO_CAPACITY,
        /** Set by WildFly when the worker exceeds its time limit. */
        TIMEOUT
    }

    public static final int MAX_PAGES = 200;

    private EngineProtocol() {}
}
