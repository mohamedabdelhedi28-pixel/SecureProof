package tn.supcom.secureproof.api.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.store.DistributionRecord;
import tn.supcom.secureproof.api.store.DistributionRepository;
import tn.supcom.secureproof.api.store.JpaDistributionRepository;
import tn.supcom.secureproof.api.store.JpaVerificationRepository;
import tn.supcom.secureproof.api.store.VerificationRecord;
import tn.supcom.secureproof.api.store.VerificationRepository;
import tn.supcom.secureproof.api.store.VerificationStatus;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.IdentityStore;
import tn.supcom.secureproof.iam.store.JpaUserRepository;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Migration 003 + JPA mapping of distributions and downloads (H2, MySQL mode). */
class JpaDistributionRepositoryTest {

    private static final SecureRandom RNG = new SecureRandom();

    private JpaTestSupport db;
    private DistributionRepository repo;
    private UserAccount issuer;
    private UserAccount alice;
    private UserAccount bob;
    private final String doc = UUID.randomUUID().toString();

    @BeforeEach
    void setUp() {
        db = new JpaTestSupport();
        repo = db.transactional(DistributionRepository.class, new JpaDistributionRepository(db.em));
        IdentityStore ids = new IdentityStore(db.transactional(UserRepository.class, new JpaUserRepository(db.em)));
        issuer = ids.create("issuer@x.tn", "issuer long password".toCharArray(), UserRole.EMETTEUR);
        alice = ids.create("alice@x.tn", "alice long password!".toCharArray(), UserRole.DESTINATAIRE);
        bob = ids.create("bob@x.tn", "bob long password!!!".toCharArray(), UserRole.DESTINATAIRE);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private DistributionRecord d(UserAccount recipient, Instant at) {
        byte[] fp = new byte[8];
        RNG.nextBytes(fp);
        return new DistributionRecord(UUID.randomUUID().toString(), doc, recipient.id(), issuer.id(),
                HexFormat.of().formatHex(fp), "c".repeat(64), UUID.randomUUID().toString(),
                at.truncatedTo(ChronoUnit.MICROS), null, null, "a".repeat(64), 1);
    }

    @Test
    void saveAll_thenQueries() {
        Instant t = Instant.now();
        DistributionRecord older = d(alice, t.minusSeconds(5));
        DistributionRecord newer = d(bob, t);
        repo.saveAll(List.of(older, newer));

        assertEquals(older, repo.findById(older.id()).orElseThrow());
        assertEquals(List.of(newer, older), repo.findByDocument(doc));
        assertEquals(List.of(older), repo.findByRecipient(alice.id()));
        assertEquals(List.of(newer, older), repo.findByDocumentAndCopySha(doc, "c".repeat(64)));
        assertTrue(repo.findByDocumentAndCopySha(doc, "d".repeat(64)).isEmpty());
        assertEquals(2, repo.activeRecipients(doc).size());
    }

    @Test
    void batchIsAllOrNothing() {
        DistributionRecord ok = d(alice, Instant.now());
        DistributionRecord sameFingerprint = new DistributionRecord(UUID.randomUUID().toString(), doc, bob.id(),
                issuer.id(), ok.fingerprintId(), "c".repeat(64), UUID.randomUUID().toString(), ok.distributedAt(),
                null, null, "a".repeat(64), 1);
        assertThrows(RuntimeException.class, () -> repo.saveAll(List.of(ok, sameFingerprint)));
        assertTrue(repo.findByDocument(doc).isEmpty());
    }

    @Test
    void unknownRecipient_isRefusedByTheForeignKey() {
        DistributionRecord x = d(alice, Instant.now());
        DistributionRecord bad = new DistributionRecord(x.id(), doc, UUID.randomUUID().toString(), issuer.id(),
                x.fingerprintId(), x.copySha256(), x.copyStorageKey(), x.distributedAt(), null, null, x.associationHmac(), 1);
        assertThrows(RuntimeException.class, () -> repo.saveAll(List.of(bad)));
    }

    @Test
    void revoke_onlyOnce_andOnlyTheRevocationColumnsChange() {
        DistributionRecord x = d(alice, Instant.now());
        repo.saveAll(List.of(x));
        Instant at = Instant.now().truncatedTo(ChronoUnit.MICROS);
        assertTrue(repo.revoke(x.id(), issuer.id(), at));
        assertFalse(repo.revoke(x.id(), issuer.id(), at.plusSeconds(1)));
        assertFalse(repo.revoke(UUID.randomUUID().toString(), issuer.id(), at));

        DistributionRecord after = repo.findById(x.id()).orElseThrow();
        assertEquals(at, after.revokedAt());
        assertEquals(issuer.id(), after.revokedBy());
        assertEquals(new DistributionRecord(x.id(), x.documentId(), x.recipientId(), x.distributedBy(), x.fingerprintId(),
                x.copySha256(), x.copyStorageKey(), x.distributedAt(), at, issuer.id(), x.associationHmac(), 1), after);
        assertTrue(repo.activeRecipients(doc).isEmpty());
    }

    @Test
    void halfRevocation_isRefusedByTheSchema() throws SQLException {
        DistributionRecord x = d(alice, Instant.now());
        repo.saveAll(List.of(x));
        try (Connection c = db.jdbc(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "UPDATE distributions SET revoked_at = CURRENT_TIMESTAMP WHERE id = '" + x.id() + "'"));
        }
    }

    @Test
    void downloadsAreCountedPerDistribution() {
        DistributionRecord a = d(alice, Instant.now()), b = d(bob, Instant.now());
        repo.saveAll(List.of(a, b));
        Instant t = Instant.now().truncatedTo(ChronoUnit.MICROS);
        repo.recordDownload(UUID.randomUUID().toString(), a.id(), alice.id(), t);
        repo.recordDownload(UUID.randomUUID().toString(), a.id(), alice.id(), t.plusSeconds(1));
        repo.recordDownload(UUID.randomUUID().toString(), b.id(), bob.id(), t);
        assertEquals(Map.of(a.id(), 2L, b.id(), 1L), repo.downloadCounts(doc));
        assertTrue(repo.downloadCounts(UUID.randomUUID().toString()).isEmpty());
    }

    @Test
    void verificationKeepsTheMatchedDistribution() {
        VerificationRepository verifications = db.transactional(VerificationRepository.class, new JpaVerificationRepository(db.em));
        String dist = UUID.randomUUID().toString();
        VerificationRecord v = new VerificationRecord(UUID.randomUUID().toString(), doc, "c".repeat(64),
                UUID.randomUUID().toString(), VerificationStatus.INTACT, issuer.id(),
                Instant.now().truncatedTo(ChronoUnit.MICROS), dist);
        verifications.save(v);
        assertEquals(List.of(v), verifications.findByDocument(doc));
    }
}
