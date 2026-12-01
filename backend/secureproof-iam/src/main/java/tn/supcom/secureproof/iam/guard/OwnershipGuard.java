package tn.supcom.secureproof.iam.guard;

import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.SecurityContext;

/**
 * Anti-IDOR / anti-BOLA guard.
 * Call requireOwner() on every endpoint that returns or mutates a resource
 * tied to a specific user, so role checks alone (@RolesAllowed) cannot be
 * bypassed by substituting another user's resource ID in the URL.
 */
public final class OwnershipGuard {

    private OwnershipGuard() {}

    public static void requireOwner(SecurityContext sc, String resourceOwnerId) {
        if (sc == null || sc.getUserPrincipal() == null) {
            throw new ForbiddenException("Authentication required to access this resource");
        }
        String callerId = sc.getUserPrincipal().getName();
        if (!callerId.equals(resourceOwnerId) && !sc.isUserInRole("ADMIN")) {
            throw new ForbiddenException("Access denied: resource belongs to another user");
        }
    }
}
