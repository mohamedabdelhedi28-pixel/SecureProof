package tn.supcom.secureproof.iam.session;

import jakarta.enterprise.context.RequestScoped;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.paseto.TokenClaims;

import java.time.Duration;
import java.time.Instant;

/**
 * The authenticated account of the current request, filled by PasetoAuthFilter.
 * The account is the one currently in the store (role changes and deactivation
 * take effect immediately), not a copy frozen in the token.
 */
@RequestScoped
public class CurrentSession {

    private UserAccount user;
    private TokenClaims claims;

    public void set(UserAccount user, TokenClaims claims) {
        this.user = user;
        this.claims = claims;
    }

    public boolean isAuthenticated() {
        return user != null;
    }

    /** @throws ProblemException 401 if nobody is logged in. */
    public UserAccount user() {
        if (user == null) throw ProblemException.unauthorized("Authentication required");
        return user;
    }

    public String userId() {
        return user().id();
    }

    public boolean hasRole(UserRole role) {
        return user != null && user.role() == role;
    }

    public TokenClaims claims() {
        if (claims == null) throw ProblemException.unauthorized("Authentication required");
        return claims;
    }

    /**
     * Sensitive operations (role change, revocation...) need a password typed recently
     * (cahier conceptuel §4.4.2, SEC-AUTH-07).
     */
    public void requireRecentAuthentication(Duration maxAge) {
        long age = Instant.now().getEpochSecond() - claims().authTime();
        if (age > maxAge.toSeconds()) {
            throw ProblemException.reauthenticationRequired();
        }
    }
}
