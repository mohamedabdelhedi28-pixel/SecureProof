package tn.supcom.secureproof.iam.guard;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.session.CurrentSession;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class OwnershipGuardTest {

    private static CurrentSession sessionOf(String id, UserRole role) {
        CurrentSession s = new CurrentSession();
        s.set(new UserAccount(id, id + "@x.tn", "h", role, true, Instant.now()), null);
        return s;
    }

    @Test
    void owner_isAllowed() {
        assertDoesNotThrow(() -> OwnershipGuard.requireOwnerOrAdmin(sessionOf("bob", UserRole.EMETTEUR), "bob"));
    }

    @Test
    void sameRole_otherUser_gets404_notForbidden() {
        ProblemException e = assertThrows(ProblemException.class,
                () -> OwnershipGuard.requireOwnerOrAdmin(sessionOf("bob", UserRole.EMETTEUR), "charlie"));
        assertEquals(404, e.getResponse().getStatus(), "IDOR attempt must look like a missing document");
    }

    @Test
    void admin_isAllowed() {
        assertDoesNotThrow(() -> OwnershipGuard.requireOwnerOrAdmin(sessionOf("root", UserRole.ADMIN), "charlie"));
    }

    @Test
    void anonymous_gets401() {
        ProblemException e = assertThrows(ProblemException.class,
                () -> OwnershipGuard.requireOwnerOrAdmin(new CurrentSession(), "charlie"));
        assertEquals(401, e.getResponse().getStatus());
    }
}
