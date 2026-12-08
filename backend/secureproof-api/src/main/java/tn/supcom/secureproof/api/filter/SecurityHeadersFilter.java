package tn.supcom.secureproof.api.filter;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.ext.Provider;

/**
 * Headers on every API response.
 *
 * - Cache-Control: no-store — API answers (and later PDF downloads) must never be kept
 *   by the browser, a proxy or the PWA service worker (I-04, SEC-WEB-06/08).
 * - A JSON API never needs to be framed or to load anything: CSP default-src 'none'.
 * - X-Request-Id lets a user quote the id that appears in the audit log.
 *
 * HSTS and TLS are configured on Undertow by the deployment scripts.
 */
@Provider
public class SecurityHeadersFilter implements ContainerResponseFilter {

    @Override
    public void filter(ContainerRequestContext req, ContainerResponseContext res) {
        MultivaluedMap<String, Object> h = res.getHeaders();
        h.putSingle("Cache-Control", "no-store");
        h.putSingle("Pragma", "no-cache");
        h.putSingle("X-Content-Type-Options", "nosniff");
        h.putSingle("X-Frame-Options", "DENY");
        h.putSingle("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'");
        h.putSingle("Referrer-Policy", "no-referrer");
        Object requestId = req.getProperty(RequestContextFilter.REQUEST_ID_PROPERTY);
        if (requestId != null) {
            h.putSingle("X-Request-Id", requestId);
        }
    }
}
