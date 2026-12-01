package tn.supcom.secureproof.iam.filter;

import jakarta.ws.rs.core.SecurityContext;
import tn.supcom.secureproof.iam.paseto.TokenClaims;

import java.security.Principal;

public class PasetoSecurityContext implements SecurityContext {

    private final TokenClaims claims;

    public PasetoSecurityContext(TokenClaims claims) {
        this.claims = claims;
    }

    @Override
    public Principal getUserPrincipal() {
        return claims != null ? claims::sub : null;
    }

    @Override
    public boolean isUserInRole(String role) {
        return claims != null && claims.role().name().equals(role);
    }

    @Override
    public boolean isSecure() {
        return true;
    }

    @Override
    public String getAuthenticationScheme() {
        return "PASETO";
    }

    public TokenClaims getClaims() {
        return claims;
    }
}
