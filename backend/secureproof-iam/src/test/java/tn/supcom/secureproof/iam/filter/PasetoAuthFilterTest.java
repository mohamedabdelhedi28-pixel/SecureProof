package tn.supcom.secureproof.iam.filter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.paseto.PasetoTestSupport;
import tn.supcom.secureproof.iam.paseto.PasetoV4Public;
import tn.supcom.secureproof.iam.paseto.TokenClaims;
import tn.supcom.secureproof.iam.session.InMemorySessionRevocationList;
import tn.supcom.secureproof.iam.store.IdentityStore;
import tn.supcom.secureproof.iam.store.InMemoryUserRepository;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class PasetoAuthFilterTest {

    private PasetoAuthFilter filter;
    private UserAccount bob;
    private UserAccount admin;

    @BeforeEach
    void setUp() {
        filter = new PasetoAuthFilter();
        filter.paseto = PasetoTestSupport.newProvider();
        filter.identityStore = new IdentityStore(new InMemoryUserRepository());
        filter.revocations = new InMemorySessionRevocationList();
        bob = filter.identityStore.create("bob@x.tn", "bob's long password".toCharArray(), UserRole.EMETTEUR);
        admin = filter.identityStore.create("admin@x.tn", "admin long password".toCharArray(), UserRole.ADMIN);
    }

    private String tokenFor(UserAccount u) {
        return filter.paseto.issue(PasetoV4Public.newClaims(u.id(), u.email(), u.role()));
    }

    @Test
    void validToken_resolvesCurrentAccount() {
        assertEquals(bob.id(), filter.resolve(tokenFor(bob)).orElseThrow().user().id());
    }

    @Test
    void roleChange_takesEffectImmediately_evenWithOldToken() {
        String token = tokenFor(bob);
        filter.identityStore.updateRole(bob.id(), UserRole.DESTINATAIRE);
        assertEquals(UserRole.DESTINATAIRE, filter.resolve(token).orElseThrow().user().role());
    }

    @Test
    void disabledAccount_isRejected() {
        String token = tokenFor(bob);
        filter.identityStore.updateEnabled(bob.id(), false);
        assertTrue(filter.resolve(token).isEmpty());
    }

    @Test
    void revokedToken_isRejected() {
        String token = tokenFor(bob);
        TokenClaims claims = filter.paseto.verify(token).orElseThrow();
        filter.revocations.revoke(claims.jti(), claims.exp());
        assertTrue(filter.resolve(token).isEmpty(), "logout must invalidate the token server-side");
    }

    @Test
    void sessionOlderThanAbsoluteLimit_isRejected() {
        long now = Instant.now().getEpochSecond();
        TokenClaims old = new TokenClaims(admin.id(), admin.email(), admin.role(), now, now + 600, "jti",
                "csrf", now - PasetoAuthFilter.MAX_SESSION_SECONDS - 1);
        assertTrue(filter.resolve(filter.paseto.issue(old)).isEmpty());
    }

    @Test
    void garbageOrMissing_isAnonymous() {
        assertTrue(filter.resolve(null).isEmpty());
        assertTrue(filter.resolve("").isEmpty());
        assertTrue(filter.resolve("v4.public.xxx").isEmpty());
    }
}
