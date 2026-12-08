package tn.supcom.secureproof.api.filter;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;

/**
 * 100 requests/min/IP on the whole API, answered with 429 + Retry-After (D-02).
 *
 * Rejections are deliberately not written to the audit log: under a flood that would
 * turn the protection into a way to fill the log.
 */
@Provider
@PreMatching
@ApplicationScoped
@Priority(200)
public class RateLimitFilter implements ContainerRequestFilter {

    @Inject RateLimits rateLimits;
    @Inject RequestMetadata requestMetadata;

    @Override
    public void filter(ContainerRequestContext ctx) {
        long retryAfter = rateLimits.acquireRequest(requestMetadata.clientIp());
        if (retryAfter > 0) {
            throw ProblemException.tooManyRequests(retryAfter);
        }
    }
}
