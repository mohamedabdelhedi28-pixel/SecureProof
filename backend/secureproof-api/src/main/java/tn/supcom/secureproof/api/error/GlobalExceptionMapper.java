package tn.supcom.secureproof.api.error;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.bind.JsonbException;
import jakarta.ws.rs.ProcessingException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;

/**
 * RFC 9457 Problem Details for every error.
 *
 * - Only {@link ProblemException} details (written by us) are shown to the client.
 *   Any other exception message — RESTEasy's included, which may contain URLs or class
 *   names — is replaced by the generic HTTP reason phrase.
 * - Unexpected exceptions become a generic 500 and are logged server-side with the
 *   request id; no stack trace, SQL or path ever reaches the client.
 * - Malformed JSON / unknown enum values become 400 instead of 500.
 */
@Provider
@ApplicationScoped
public class GlobalExceptionMapper implements ExceptionMapper<Throwable> {

    static final String PROBLEM_TYPE = "application/problem+json";
    static final String BASE_URI = "https://secureproof.supcom.tn/errors/";
    private static final System.Logger LOG = System.getLogger(GlobalExceptionMapper.class.getName());

    @Context UriInfo uriInfo;
    @Inject RequestMetadata requestMetadata;

    @Override
    public Response toResponse(Throwable ex) {
        Problem p = toProblem(ex);
        if (p.status() >= 500) {
            LOG.log(System.Logger.Level.ERROR, "Unhandled error, requestId=" + requestId(), ex);
        }

        String body = Json.createObjectBuilder()
                .add("type", BASE_URI + p.slug())
                .add("title", p.title())
                .add("status", p.status())
                .add("detail", p.detail())
                .add("instance", instance())
                .add("requestId", requestId())
                .build()
                .toString();

        Response.ResponseBuilder rb = Response.status(p.status()).type(PROBLEM_TYPE).entity(body);
        if (p.retryAfterSeconds() > 0) {
            rb.header("Retry-After", p.retryAfterSeconds());
        }
        return rb.build();
    }

    record Problem(int status, String slug, String title, String detail, long retryAfterSeconds) {}

    static Problem toProblem(Throwable ex) {
        if (ex instanceof ProblemException pe) {
            int status = pe.getResponse().getStatus();
            String title = reason(status);
            String detail = pe.detail() == null || pe.detail().isBlank() ? title : pe.detail();
            return new Problem(status, pe.slug(), title, detail, pe.retryAfterSeconds());
        }
        if (ex instanceof WebApplicationException wae) {
            int status = wae.getResponse().getStatus();
            String title = reason(status);
            return new Problem(status, slugify(title), title, title, 0);
        }
        if (ex instanceof ProcessingException || ex instanceof JsonbException) {
            return new Problem(400, "malformed-request", "Bad Request",
                    "The request body is malformed or contains invalid values", 0);
        }
        return new Problem(500, "internal-error", "Internal Server Error",
                "An unexpected error occurred. Quote the requestId when contacting support.", 0);
    }

    private static String reason(int status) {
        if (status == 429) return "Too Many Requests";
        if (status == 422) return "Unprocessable Content";
        Response.Status s = Response.Status.fromStatusCode(status);
        return s != null ? s.getReasonPhrase() : "Error";
    }

    private static String slugify(String s) {
        return s.toLowerCase().replaceAll("[^a-z0-9]+", "-");
    }

    private String instance() {
        try {
            return uriInfo != null ? uriInfo.getPath() : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    private String requestId() {
        try {
            return requestMetadata != null ? requestMetadata.requestId() : RequestMetadata.UNKNOWN;
        } catch (RuntimeException e) {
            return RequestMetadata.UNKNOWN;
        }
    }
}
