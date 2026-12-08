package tn.supcom.secureproof.iam.filter;

import jakarta.ws.rs.core.SecurityContext;
import tn.supcom.secureproof.iam.model.UserAccount;

import java.security.Principal;

/**
 * JAX-RS view of the session. The principal name is the account id (UUID), and roles
 * come from the account as currently stored.
 */
public class PasetoSecurityContext implements SecurityContext {

    private final UserAccount user;
    private final boolean secure;

    public PasetoSecurityContext(UserAccount user, boolean secure) {
        this.user = user;
        this.secure = secure;
    }

    public static PasetoSecurityContext anonymous(boolean secure) {
        return new PasetoSecurityContext(null, secure);
    }

    @Override
    public Principal getUserPrincipal() {
        if (user == null) return null;
        String id = user.id();
        return () -> id;
    }

    @Override
    public boolean isUserInRole(String role) {
        return user != null && user.role().name().equals(role);
    }

    @Override
    public boolean isSecure() {
        return secure;
    }

    @Override
    public String getAuthenticationScheme() {
        return user == null ? null : "PASETO-COOKIE";
    }
}
