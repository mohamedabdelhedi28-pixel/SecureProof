package tn.supcom.secureproof.iam.guard;

import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.session.CurrentSession;

/**
 * Object-level authorization, anti-IDOR / anti-BOLA (I-01, SEC-AUTHZ-02/03).
 *
 * The role check (@RolesAllowed) says "may this kind of user call this endpoint";
 * this guard says "may this user touch this particular object". Two users with the same
 * role do not get the same documents.
 *
 * A refusal is reported as 404, exactly like a non-existent id, so an attacker cannot
 * learn which ids exist (cahier conceptuel §4.4.2).
 */
public final class OwnershipGuard {

    private OwnershipGuard() {}

    public static void requireOwnerOrAdmin(CurrentSession session, String resourceOwnerId) {
        if (session == null || !session.isAuthenticated()) {
            throw ProblemException.unauthorized("Authentication required");
        }
        boolean owner = session.userId().equals(resourceOwnerId);
        if (!owner && !session.hasRole(UserRole.ADMIN)) {
            throw ProblemException.notFound();
        }
    }
}
