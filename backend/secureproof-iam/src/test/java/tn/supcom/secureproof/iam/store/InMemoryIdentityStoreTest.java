package tn.supcom.secureproof.iam.store;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryIdentityStoreTest {

    private final InMemoryIdentityStore store = new InMemoryIdentityStore(); // no seeding outside CDI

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
}
