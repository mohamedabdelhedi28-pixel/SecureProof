package tn.supcom.secureproof.iam.filter;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.Cookie;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.paseto.PasetoV4Public;
import tn.supcom.secureproof.iam.paseto.TokenClaims;
import tn.supcom.secureproof.iam.session.CurrentSession;
import tn.supcom.secureproof.iam.session.SessionCookies;
import tn.supcom.secureproof.iam.session.SessionRevocationList;
import tn.supcom.secureproof.iam.store.InMemoryIdentityStore;

import java.time.Instant;
import java.util.Optional;

/**
 * Authentication (runs before authorization).
 *
 * Reads the PASETO token from the HttpOnly session cookie only — no Authorization
 * header, so the token is never handled by frontend JavaScript (S-02).
 *
 * A token is accepted only if: signature and expiry are valid, it was not revoked
 * (logout), the session is younger than {@link #MAX_SESSION_SECONDS}, and the account
 * still exists and is enabled. Otherwise the request continues as anonymous and the
 * endpoint's security annotation decides.
 */
@Provider
@ApplicationScoped
@Priority(Priorities.AUTHENTICATION)
public class PasetoAuthFilter implements ContainerRequestFilter {

    public static final String CLAIMS_PROPERTY = "secureproof.session.claims";
    /** Absolute session limit: after 8 h the user must type the password again. */
    public static final long MAX_SESSION_SECONDS = 8 * 3600L;

    @Inject PasetoV4Public paseto;
    @Inject InMemoryIdentityStore identityStore;
    @Inject SessionRevocationList revocations;
    @Inject CurrentSession currentSession;
    @Inject RequestMetadata requestMetadata;

    @Override
    public void filter(ContainerRequestContext ctx) {
        boolean secure = ctx.getSecurityContext() != null && ctx.getSecurityContext().isSecure();
        Cookie cookie = ctx.getCookies().get(SessionCookies.NAME);
        Optional<Resolved> session = resolve(cookie == null ? null : cookie.getValue());

        if (session.isEmpty()) {
            ctx.setSecurityContext(PasetoSecurityContext.anonymous(secure));
            return;
        }
        Resolved s = session.get();
        ctx.setProperty(CLAIMS_PROPERTY, s.claims());
        currentSession.set(s.user(), s.claims());
        if (requestMetadata != null) requestMetadata.setActorId(s.user().id());
        ctx.setSecurityContext(new PasetoSecurityContext(s.user(), secure));
    }

    record Resolved(UserAccount user, TokenClaims claims) {}

    Optional<Resolved> resolve(String token) {
        if (token == null || token.isEmpty()) return Optional.empty();
        Optional<TokenClaims> verified = paseto.verify(token);
        if (verified.isEmpty()) return Optional.empty();
        TokenClaims claims = verified.get();
        if (revocations.isRevoked(claims.jti())) return Optional.empty();
        if (Instant.now().getEpochSecond() - claims.authTime() > MAX_SESSION_SECONDS) return Optional.empty();
        return identityStore.findById(claims.sub())
                .filter(UserAccount::enabled)
                .map(user -> new Resolved(user, claims));
    }
}
