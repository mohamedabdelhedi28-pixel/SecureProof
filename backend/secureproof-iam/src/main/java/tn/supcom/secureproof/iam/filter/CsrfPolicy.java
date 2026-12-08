package tn.supcom.secureproof.iam.filter;

import tn.supcom.secureproof.iam.paseto.TokenClaims;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Set;

/**
 * Anti-CSRF decision (T-05, SEC-WEB-01), kept free of JAX-RS types so it is easy to test.
 *
 * For state-changing methods (POST, PUT, PATCH, DELETE):
 *  1. If the browser sent an Origin header, it must be one of the allowed origins
 *     (also protects public endpoints such as login against login-CSRF).
 *  2. If the request carries a session and the endpoint is not public, the
 *     X-CSRF-Token header must equal the token bound to that session (synchronizer
 *     token stored inside the signed PASETO claims; compared in constant time).
 *
 * Safe methods (GET, HEAD, OPTIONS) must not change state and are not checked.
 */
public final class CsrfPolicy {

    public enum Verdict { OK, BAD_ORIGIN, BAD_TOKEN }

    private static final Set<String> STATE_CHANGING = Set.of("POST", "PUT", "PATCH", "DELETE");

    private CsrfPolicy() {}

    public static Verdict check(String method, String origin, String headerToken, TokenClaims session,
                                boolean publicEndpoint, List<String> allowedOrigins) {
        if (method == null || !STATE_CHANGING.contains(method.toUpperCase())) {
            return Verdict.OK;
        }
        if (origin != null && allowedOrigins.stream().noneMatch(origin::equalsIgnoreCase)) {
            return Verdict.BAD_ORIGIN;
        }
        if (session != null && !publicEndpoint) {
            if (headerToken == null || !constantTimeEquals(headerToken, session.csrf())) {
                return Verdict.BAD_TOKEN;
            }
        }
        return Verdict.OK;
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
