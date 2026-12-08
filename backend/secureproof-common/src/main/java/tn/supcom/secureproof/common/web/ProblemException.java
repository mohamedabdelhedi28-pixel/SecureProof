package tn.supcom.secureproof.common.web;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

/**
 * Application error whose {@code detail} was written by us and is safe to show to clients.
 *
 * The global exception mapper only echoes the message of a ProblemException. Messages of
 * any other exception (including RESTEasy's own, which can contain URLs or class names)
 * are replaced by a generic title, so internal details never leak.
 */
public class ProblemException extends WebApplicationException {

    private final String slug;
    private final String detail;
    private final long retryAfterSeconds;

    public ProblemException(Response.Status status, String slug, String detail) {
        this(status.getStatusCode(), slug, detail, 0);
    }

    public ProblemException(int status, String slug, String detail, long retryAfterSeconds) {
        super(detail, status);
        this.slug = slug;
        this.detail = detail;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public String slug() {
        return slug;
    }

    public String detail() {
        return detail;
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public static ProblemException badRequest(String detail) {
        return new ProblemException(Response.Status.BAD_REQUEST, "invalid-request", detail);
    }

    public static ProblemException unauthorized(String detail) {
        return new ProblemException(Response.Status.UNAUTHORIZED, "unauthorized", detail);
    }

    public static ProblemException reauthenticationRequired() {
        return new ProblemException(Response.Status.UNAUTHORIZED, "reauthentication-required",
                "This operation requires a recent login. Please sign in again.");
    }

    public static ProblemException forbidden(String detail) {
        return new ProblemException(Response.Status.FORBIDDEN, "forbidden", detail);
    }

    /** Also used for resources the caller may not see, so existence is not disclosed (I-01). */
    public static ProblemException notFound() {
        return new ProblemException(Response.Status.NOT_FOUND, "not-found", "Resource not found");
    }

    public static ProblemException conflict(String detail) {
        return new ProblemException(Response.Status.CONFLICT, "conflict", detail);
    }

    /** The resource existed but access was withdrawn for good (e.g. a revoked distribution). */
    public static ProblemException gone(String detail) {
        return new ProblemException(Response.Status.GONE, "gone", detail);
    }

    public static ProblemException payloadTooLarge(String detail) {
        return new ProblemException(Response.Status.REQUEST_ENTITY_TOO_LARGE, "payload-too-large", detail);
    }

    public static ProblemException unsupportedMediaType(String detail) {
        return new ProblemException(Response.Status.UNSUPPORTED_MEDIA_TYPE, "unsupported-media-type", detail);
    }

    /** The request is well-formed but its content is refused (e.g. a dangerous PDF). */
    public static ProblemException unprocessable(String slug, String detail) {
        return new ProblemException(422, slug, detail, 0);
    }

    /** Temporary overload (SEC-RES-02): the client may retry after the given delay. */
    public static ProblemException serviceUnavailable(String detail, long retryAfterSeconds) {
        return new ProblemException(503, "service-unavailable", detail, Math.max(1, retryAfterSeconds));
    }

    public static ProblemException tooManyRequests(long retryAfterSeconds) {
        return new ProblemException(429, "too-many-requests",
                "Too many requests. Retry later.", Math.max(1, retryAfterSeconds));
    }
}
