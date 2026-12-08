package tn.supcom.secureproof.iam.filter;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.iam.paseto.PasetoV4Public;
import tn.supcom.secureproof.iam.paseto.TokenClaims;
import tn.supcom.secureproof.iam.session.CurrentSession;
import tn.supcom.secureproof.iam.session.SessionCookies;
import tn.supcom.secureproof.iam.session.SessionRevocationList;

import java.time.Instant;

/**
 * Sliding session renewal (S-02, SEC-AUTH-06).
 *
 * Tokens live 30 min. When an active user's token is older than 10 min, a new token
 * (new jti, new expiry, same CSRF token and auth_time) is sent and the old one revoked.
 * Idle sessions therefore expire after 30 min; the absolute limit (8 h after the
 * password was typed) is enforced by PasetoAuthFilter.
 */
@Provider
@ApplicationScoped
public class SessionRenewalFilter implements ContainerResponseFilter {

    static final long RENEW_AFTER_SECONDS = 10 * 60L;
    private static final System.Logger LOG = System.getLogger(SessionRenewalFilter.class.getName());

    @Inject PasetoV4Public paseto;
    @Inject SessionRevocationList revocations;
    @Inject CurrentSession currentSession;

    @Override
    public void filter(ContainerRequestContext req, ContainerResponseContext res) {
        TokenClaims claims = (TokenClaims) req.getProperty(PasetoAuthFilter.CLAIMS_PROPERTY);
        if (claims == null || res.getStatus() >= 400) return;
        // Login / logout already set the cookie themselves.
        if (res.getHeaders().containsKey(HttpHeaders.SET_COOKIE)) return;
        if (revocations.isRevoked(claims.jti())) return;

        long now = Instant.now().getEpochSecond();
        if (now - claims.iat() < RENEW_AFTER_SECONDS) return;
        if (now - claims.authTime() >= PasetoAuthFilter.MAX_SESSION_SECONDS) return;

        try {
            // Revoke first: if the database refuses (e.g. two parallel requests renewing the
            // same token), keep the current session rather than fail the user's request.
            revocations.revoke(claims.jti(), claims.exp());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.DEBUG, "Session renewal skipped", e);
            return;
        }
        TokenClaims renewed = PasetoV4Public.renewedClaims(claims, currentSession.user().role());
        res.getHeaders().add(HttpHeaders.SET_COOKIE,
                SessionCookies.session(paseto.issue(renewed), PasetoV4Public.TTL_SECONDS));
    }
}
