package tn.supcom.secureproof.iam.filter;

import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static tn.supcom.secureproof.iam.filter.AccessRule.Decision.*;

class AccessRuleTest {

    // Fixture resources ------------------------------------------------------
    static class Unannotated {
        public void open() {}
    }

    @RolesAllowed("ADMIN")
    static class AdminOnly {
        public void inherits() {}
        @PermitAll public void publicOverride() {}
        @RolesAllowed("EMETTEUR") public void emetteurOverride() {}
        @DenyAll public void denied() {}
    }

    @PermitAll
    static class Public {
        @RolesAllowed("ANALYSTE") public void restricted() {}
    }

    static class Conflicting {
        @PermitAll @DenyAll public void both() {}
    }
    // -------------------------------------------------------------------------

    private static PasetoSecurityContext as(UserRole role) {
        return new PasetoSecurityContext(new UserAccount("id", "x@y.tn", "h", role, true, Instant.now()), true);
    }

    private static final PasetoSecurityContext ANON = PasetoSecurityContext.anonymous(true);

    private static AccessRule rule(Class<?> c, String method) throws Exception {
        return AccessRule.of(c.getMethod(method), c);
    }

    @Test
    void noAnnotation_isDeniedByDefault() throws Exception {
        AccessRule r = rule(Unannotated.class, "open");
        assertEquals(AccessRule.Kind.DEFAULT_DENY, r.kind());
        assertEquals(UNAUTHENTICATED, r.decide(ANON));
        assertEquals(FORBIDDEN, r.decide(as(UserRole.ADMIN)), "even an admin cannot call an unclassified endpoint");
    }

    @Test
    void classLevelRoles_apply() throws Exception {
        AccessRule r = rule(AdminOnly.class, "inherits");
        assertEquals(ALLOW, r.decide(as(UserRole.ADMIN)));
        assertEquals(FORBIDDEN, r.decide(as(UserRole.EMETTEUR)));
        assertEquals(UNAUTHENTICATED, r.decide(ANON));
    }

    @Test
    void methodLevel_overridesClassLevel() throws Exception {
        assertEquals(ALLOW, rule(AdminOnly.class, "publicOverride").decide(ANON));
        assertEquals(ALLOW, rule(AdminOnly.class, "emetteurOverride").decide(as(UserRole.EMETTEUR)));
        assertEquals(FORBIDDEN, rule(AdminOnly.class, "emetteurOverride").decide(as(UserRole.ADMIN)));
        assertEquals(FORBIDDEN, rule(AdminOnly.class, "denied").decide(as(UserRole.ADMIN)));
        assertEquals(UNAUTHENTICATED, rule(Public.class, "restricted").decide(ANON));
    }

    @Test
    void conflictingAnnotations_mostRestrictiveWins() throws Exception {
        assertEquals(AccessRule.Kind.DENY_ALL, rule(Conflicting.class, "both").kind());
    }
}
