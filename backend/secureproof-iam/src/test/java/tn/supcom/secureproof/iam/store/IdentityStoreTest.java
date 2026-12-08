package tn.supcom.secureproof.iam.store;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import static org.junit.jupiter.api.Assertions.*;

class IdentityStoreTest {

    private final InMemoryUserRepository repo = new InMemoryUserRepository();
    private final IdentityStore store = new IdentityStore(repo);

    @Test
    void emailIsNormalised_forCreateAndLogin() {
        store.create("  Alice@Example.TN ", "correct horse battery".toCharArray(), UserRole.EMETTEUR);
        assertTrue(store.authenticate("alice@example.tn", "correct horse battery".toCharArray()).isPresent());
        assertThrows(IllegalArgumentException.class,
                () -> store.create("ALICE@example.tn", "another password!".toCharArray(), UserRole.ANALYSTE));
    }

    @Test
    void wrongPassword_unknownEmail_disabledAccount_allLookTheSame() {
        UserAccount a = store.create("bob@x.tn", "bob's long password".toCharArray(), UserRole.EMETTEUR);
        store.create("admin@x.tn", "admin's long password".toCharArray(), UserRole.ADMIN);
        store.updateEnabled(a.id(), false);
        assertTrue(store.authenticate("bob@x.tn", "bob's long password".toCharArray()).isEmpty());
        assertTrue(store.authenticate("bob@x.tn", "wrong".toCharArray()).isEmpty());
        assertTrue(store.authenticate("nobody@x.tn", "whatever".toCharArray()).isEmpty());
    }

    @Test
    void lastEnabledAdmin_cannotBeDemotedOrDisabled() {
        UserAccount admin = store.create("admin@x.tn", "admin's long password".toCharArray(), UserRole.ADMIN);
        assertThrows(IllegalStateException.class, () -> store.updateRole(admin.id(), UserRole.EMETTEUR));
        assertThrows(IllegalStateException.class, () -> store.updateEnabled(admin.id(), false));

        store.create("admin2@x.tn", "admin2 long password".toCharArray(), UserRole.ADMIN);
        assertEquals(UserRole.EMETTEUR, store.updateRole(admin.id(), UserRole.EMETTEUR).role());
    }

    @Test
    void toString_neverContainsTheHash() {
        UserAccount a = store.create("c@x.tn", "c's long password!".toCharArray(), UserRole.ANALYSTE);
        assertFalse(a.toString().contains(a.hashedPassword()));
    }

    @Test
    void createdAt_isTruncatedToMicroseconds_likeTheDatabase() {
        UserAccount a = store.create("d@x.tn", "d's long password!".toCharArray(), UserRole.ANALYSTE);
        assertEquals(0, a.createdAt().getNano() % 1000);
    }

    @Test
    void seeding_withoutConfiguration_inProdMode_createsNobody() {
        store.seedInitialAdmin(); // no secureproof.mode=dev in unit tests -> prod
        assertTrue(repo.findAll().isEmpty());
    }

    @Test
    void seeding_isIdempotent_andNeverResetsAnExistingAdmin() {
        System.setProperty(IdentityStore.ADMIN_EMAIL_SETTING, "Boss@X.tn");
        System.setProperty(IdentityStore.ADMIN_PASSWORD_SETTING, "first long password");
        try {
            store.seedInitialAdmin();
            System.setProperty(IdentityStore.ADMIN_PASSWORD_SETTING, "second long password");
            store.seedInitialAdmin();
            assertEquals(1, repo.findAll().size());
            assertTrue(store.authenticate("boss@x.tn", "first long password".toCharArray()).isPresent());
            assertTrue(store.authenticate("boss@x.tn", "second long password".toCharArray()).isEmpty());
        } finally {
            System.clearProperty(IdentityStore.ADMIN_EMAIL_SETTING);
            System.clearProperty(IdentityStore.ADMIN_PASSWORD_SETTING);
        }
    }

    @Test
    void unknownId_cannotBeUpdated() {
        assertThrows(java.util.NoSuchElementException.class,
                () -> store.updateRole("00000000-0000-0000-0000-000000000000", UserRole.ADMIN));
    }
}
