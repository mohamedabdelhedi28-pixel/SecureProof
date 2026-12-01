package tn.supcom.secureproof.iam.filter;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.iam.paseto.PasetoV4Public;
import tn.supcom.secureproof.iam.paseto.TokenClaims;

import java.util.Optional;

/**
 * Runs at AUTHENTICATION priority. Validates the PASETO v4.public bearer token
 * and installs a PasetoSecurityContext so @RolesAllowed enforcement has a principal.
 * Absent or invalid tokens set an anonymous SecurityContext — the endpoint's own
 * @RolesAllowed / @PermitAll / @DenyAll annotation then decides whether to allow or reject.
 */
@Provider
@ApplicationScoped
@Priority(Priorities.AUTHENTICATION)
public class PasetoAuthFilter implements ContainerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    @Inject
    PasetoV4Public pasetoProvider;

    @Override
    public void filter(ContainerRequestContext ctx) {
        String authHeader = ctx.getHeaderString(HttpHeaders.AUTHORIZATION);
        TokenClaims claims = null;

        if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
            String rawToken = authHeader.substring(BEARER_PREFIX.length());
            Optional<TokenClaims> verified = pasetoProvider.verify(rawToken);
            claims = verified.orElse(null);
        }

        ctx.setSecurityContext(new PasetoSecurityContext(claims));
    }
}
