package tn.supcom.secureproof.api.persistence;

import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.store.AnalysisRecord;
import tn.supcom.secureproof.api.store.AnalysisRepository;
import tn.supcom.secureproof.api.store.JpaAnalysisRepository;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.IdentityStore;
import tn.supcom.secureproof.iam.store.JpaUserRepository;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Migration 004 + JPA mapping of analyses (H2, MySQL mode). */
class JpaAnalysisRepositoryTest {

    @Test
    void saveAndRead_newestFirst_andSchemaRefusesUnknownConfidence() {
        try (JpaTestSupport db = new JpaTestSupport()) {
            AnalysisRepository repo = db.transactional(AnalysisRepository.class, new JpaAnalysisRepository(db.em));
            String analyst = new IdentityStore(db.transactional(UserRepository.class, new JpaUserRepository(db.em)))
                    .create("a@x.tn", "analyst long password".toCharArray(), UserRole.ANALYSTE).id();
            Instant t = Instant.now().truncatedTo(ChronoUnit.MICROS);
            AnalysisRecord older = record(analyst, t.minusSeconds(5), "PROBABLE", null);
            AnalysisRecord newer = record(analyst, t, "CONFIRMED", UUID.randomUUID().toString());
            repo.save(older);
            repo.save(newer);
            assertEquals(List.of(newer, older), repo.findRecent());
            assertEquals(older, repo.findById(older.id()).orElseThrow());
            assertThrows(RuntimeException.class, () -> repo.save(record(analyst, t, "CERTAIN", null)));
        }
    }

    private static AnalysisRecord record(String analyst, Instant at, String confidence, String distribution) {
        return new AnalysisRecord(UUID.randomUUID().toString(), analyst, at, "a".repeat(64),
                UUID.randomUUID().toString(), "MODIFIED", confidence, UUID.randomUUID().toString(), distribution,
                "b".repeat(64), UUID.randomUUID().toString(), "c".repeat(64), 1);
    }
}
