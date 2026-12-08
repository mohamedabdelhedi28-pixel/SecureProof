package tn.supcom.secureproof.api.filter;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.common.web.RequestMetadata;

import java.util.UUID;

/**
 * First filter of every request: assigns a server-generated request id and records the
 * client IP, for audit entries (R-02, SEC-NR-01) and rate limiting.
 *
 * A client-supplied X-Request-Id is ignored on purpose: it would let a client inject
 * arbitrary text into the audit trail or collide with another request's id.
 */
@Provider
@PreMatching
@ApplicationScoped
@Priority(100)
public class RequestContextFilter implements ContainerRequestFilter {

    public static final String REQUEST_ID_PROPERTY = "secureproof.requestId";

    @Inject RequestMetadata requestMetadata;
    @Context HttpServletRequest servletRequest;

    @Override
    public void filter(ContainerRequestContext ctx) {
        String requestId = UUID.randomUUID().toString();
        requestMetadata.setRequestId(requestId);
        requestMetadata.setClientIp(servletRequest != null ? servletRequest.getRemoteAddr() : RequestMetadata.UNKNOWN);
        ctx.setProperty(REQUEST_ID_PROPERTY, requestId);
    }
}
