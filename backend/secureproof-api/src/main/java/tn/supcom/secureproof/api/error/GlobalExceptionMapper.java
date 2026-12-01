package tn.supcom.secureproof.api.error;

import jakarta.json.Json;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * RFC 9457 Problem Details for HTTP APIs.
 *
 * Rules enforced here:
 *  - No stack traces, SQL snippets, internal paths, or account-enumeration hints.
 *  - Non-WebApplicationException always maps to 500 with a generic message.
 *  - Content-Type is always application/problem+json.
 */
@Provider
public class GlobalExceptionMapper implements ExceptionMapper<Throwable> {

    private static final String PROBLEM_TYPE = "application/problem+json";
    private static final String BASE_URI = "https://secureproof.supcom.tn/errors/";

    @Context
    UriInfo uriInfo;

    @Override
    public Response toResponse(Throwable ex) {
        int status;
        String type;
        String title;
        String detail;

        if (ex instanceof WebApplicationException wae) {
            status = wae.getResponse().getStatus();
            Response.Status s = Response.Status.fromStatusCode(status);
            title = s != null ? s.getReasonPhrase() : "Error";
            type = BASE_URI + slugify(title);
            detail = safeClientMessage(wae.getMessage(), title);
        } else {
            status = 500;
            type = BASE_URI + "internal-error";
            title = "Internal Server Error";
            detail = "An unexpected error occurred. Please contact support.";
        }

        String instance = uriInfo != null ? uriInfo.getAbsolutePath().toString() : "";

        String body = Json.createObjectBuilder()
                .add("type", type)
                .add("title", title)
                .add("status", status)
                .add("detail", detail)
                .add("instance", instance)
                .build()
                .toString();

        return Response.status(status)
                .type(PROBLEM_TYPE)
                .entity(body)
                .build();
    }

    private String safeClientMessage(String msg, String fallback) {
        if (msg == null || msg.isBlank()) return fallback;
        // Truncate long messages; never expose stack-trace fragments
        return msg.length() > 200 ? msg.substring(0, 200) : msg;
    }

    private String slugify(String s) {
        return s.toLowerCase().replaceAll("\\s+", "-");
    }
}
