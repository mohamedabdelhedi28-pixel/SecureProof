package tn.supcom.secureproof.api.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.store.JpaVerificationRepository;
import tn.supcom.secureproof.api.store.VerificationRecord;
import tn.supcom.secureproof.api.store.VerificationRepository;
import tn.supcom.secureproof.api.store.VerificationStatus;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.IdentityStore;
import tn.supcom.secureproof.iam.store.JpaUserRepository;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JpaVerificationRepositoryTest {

    private JpaTestSupport db;
    private VerificationRepository verifications;
    private UserAccount analyst;

    @BeforeEach
    void setUp() {
        db = new JpaTestSupport();
        verifications = db.transactional(VerificationRepository.class, new JpaVerificationRepository(db.em));
        analyst = new IdentityStore(db.transactional(UserRepository.class, new JpaUserRepository(db.em)))
                .create("analyst@x.tn", "analyst long password".toCharArray(), UserRole.ANALYSTE);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private VerificationRecord v(String documentId, VerificationStatus status, Instant at) {
        return new VerificationRecord(UUID.randomUUID().toString(), documentId, "f".repeat(64),
                documentId == null ? null : UUID.randomUUID().toString(), status, analyst.id(),
                at.truncatedTo(ChronoUnit.MICROS));
    }

    @Test
    void history_isPerDocument_newestFirst() {
        String doc = UUID.randomUUID().toString(); // no FK: history survives a deleted document
        Instant t = Instant.now();
        VerificationRecord older = v(doc, VerificationStatus.INTACT, t.minusSeconds(10));
        VerificationRecord newer = v(doc, VerificationStatus.MODIFIED, t);
        verifications.save(older);
        verifications.save(newer);
        verifications.save(v(null, VerificationStatus.NOT_EXTRACTABLE, t));
        assertEquals(List.of(newer, older), verifications.findByDocument(doc));
    }

    @Test
    void unknownPerformer_isRefusedByTheForeignKey() {
        VerificationRecord bad = new VerificationRecord(UUID.randomUUID().toString(), null, "f".repeat(64), null,
                VerificationStatus.UNKNOWN_ID, UUID.randomUUID().toString(), Instant.now().truncatedTo(ChronoUnit.MICROS));
        assertThrows(RuntimeException.class, () -> verifications.save(bad));
    }

    @Test
    void statusOutsideTheFourResults_isRefusedByTheSchema() throws SQLException {
        try (Connection c = db.jdbc(); Statement st = c.createStatement()) {
            assertThrows(SQLException.class, () -> st.executeUpdate(
                    "INSERT INTO document_verifications (id, document_id, submitted_sha256, extracted_id, status, "
                            + "performed_by, verified_at) VALUES ('" + UUID.randomUUID() + "', NULL, '"
                            + "f".repeat(64) + "', NULL, 'TRUSTED', '" + analyst.id() + "', CURRENT_TIMESTAMP)"));
        }
    }
}
