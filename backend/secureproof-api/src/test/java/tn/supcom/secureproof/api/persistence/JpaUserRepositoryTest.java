package tn.supcom.secureproof.api.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.IdentityStore;
import tn.supcom.secureproof.iam.store.JpaUserRepository;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JpaUserRepositoryTest {

    private JpaTestSupport db;
    private UserRepository repo;
    private IdentityStore identities;

    @BeforeEach
    void setUp() {
        db = new JpaTestSupport();
        repo = db.transactional(UserRepository.class, new JpaUserRepository(db.em));
        identities = new IdentityStore(repo);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @Test
    void createdAccount_isReadBackIdentical() {
        UserAccount created = identities.create("Alice@Example.TN", "alice long password".toCharArray(), UserRole.EMETTEUR);
        assertEquals(created, repo.findById(created.id()).orElseThrow(), "same fields, same instant (microseconds)");
        assertEquals(created, repo.findByEmail("alice@example.tn").orElseThrow());
        assertTrue(identities.authenticate("ALICE@example.tn", "alice long password".toCharArray()).isPresent());
    }

    @Test
    void passwordIsStoredHashed_neverInClear() throws SQLException {
        identities.create("bob@x.tn", "bob's secret passphrase".toCharArray(), UserRole.EMETTEUR);
        try (Connection c = db.jdbc(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT password_hash FROM users")) {
            assertTrue(rs.next());
            String stored = rs.getString(1);
            assertFalse(stored.contains("bob's secret passphrase"));
            assertTrue(stored.contains("$"), "base64(salt)$base64(argon2id)");
        }
    }

    @Test
    void duplicateEmail_isRefused() {
        identities.create("c@x.tn", "c long password!".toCharArray(), UserRole.ANALYSTE);
        assertThrows(IllegalArgumentException.class,
                () -> identities.create(" C@X.TN ", "other long password".toCharArray(), UserRole.ADMIN));
        assertEquals(1, repo.findAll().size());
    }

    @Test
    void roleAndStatusChanges_arePersisted_andLastAdminIsProtected() {
        UserAccount admin = identities.create("admin@x.tn", "admin long password".toCharArray(), UserRole.ADMIN);
        UserAccount bob = identities.create("bob@x.tn", "bob long password!".toCharArray(), UserRole.EMETTEUR);

        identities.updateRole(bob.id(), UserRole.DESTINATAIRE);
        identities.updateEnabled(bob.id(), false);
        UserAccount reloaded = repo.findById(bob.id()).orElseThrow();
        assertEquals(UserRole.DESTINATAIRE, reloaded.role());
        assertFalse(reloaded.enabled());
        assertTrue(identities.authenticate("bob@x.tn", "bob long password!".toCharArray()).isEmpty());

        assertThrows(IllegalStateException.class, () -> identities.updateRole(admin.id(), UserRole.EMETTEUR));
        assertThrows(IllegalStateException.class, () -> identities.updateEnabled(admin.id(), false));
        assertEquals(1, repo.lockAndCountEnabledAdmins());
        assertTrue(repo.anyAdmin());
    }

    @Test
    void findAll_isOldestFirst() {
        UserAccount first = identities.create("1@x.tn", "first long password".toCharArray(), UserRole.ANALYSTE);
        UserAccount second = identities.create("2@x.tn", "second long password".toCharArray(), UserRole.ANALYSTE);
        List<String> ids = repo.findAll().stream().map(UserAccount::id).toList();
        assertEquals(List.of(first.id(), second.id()), ids);
    }

    @Test
    void databaseConstraints_backUpTheApplicationRules() throws SQLException {
        identities.create("dup@x.tn", "dup long password!".toCharArray(), UserRole.ANALYSTE);
        try (Connection c = db.jdbc(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO users VALUES ('11111111-1111-1111-1111-111111111111', 'dup@x.tn', 'h', 'ANALYSTE', TRUE, CURRENT_TIMESTAMP, 0)"),
                    "unique email");
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO users VALUES ('22222222-2222-2222-2222-222222222222', 'root@x.tn', 'h', 'ROOT', TRUE, CURRENT_TIMESTAMP, 0)"),
                    "unknown role");
        }
    }

    @Test
    void unknownIds_areEmpty() {
        assertTrue(repo.findById("00000000-0000-0000-0000-000000000000").isEmpty());
        assertTrue(repo.findById(null).isEmpty());
        assertTrue(repo.findByEmail("nobody@x.tn").isEmpty());
        assertFalse(repo.anyAdmin());
    }
}
