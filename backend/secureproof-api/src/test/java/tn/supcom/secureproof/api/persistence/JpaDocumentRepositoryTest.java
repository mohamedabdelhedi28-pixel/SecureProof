package tn.supcom.secureproof.api.persistence;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.DocumentRepository;
import tn.supcom.secureproof.api.store.JpaDocumentRepository;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.IdentityStore;
import tn.supcom.secureproof.iam.store.JpaUserRepository;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JpaDocumentRepositoryTest {

    private JpaTestSupport db;
    private DocumentRepository docs;
    private UserAccount alice;
    private UserAccount bob;

    @BeforeEach
    void setUp() {
        db = new JpaTestSupport();
        docs = db.transactional(DocumentRepository.class, new JpaDocumentRepository(db.em));
        IdentityStore identities = new IdentityStore(
                db.transactional(UserRepository.class, new JpaUserRepository(db.em)));
        alice = identities.create("alice@x.tn", "alice long password".toCharArray(), UserRole.EMETTEUR);
        bob = identities.create("bob@x.tn", "bob long password!!".toCharArray(), UserRole.EMETTEUR);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private static DocumentRecord doc(String owner, String name, Instant at) {
        return new DocumentRecord(UUID.randomUUID().toString(), owner, name, "a".repeat(64), 1234,
                UUID.randomUUID().toString(), at.truncatedTo(ChronoUnit.MICROS));
    }

    @Test
    void savedDocument_isReadBackIdentical() {
        DocumentRecord d = doc(alice.id(), "contrat 🔒 été.pdf", Instant.now());
        docs.save(d);
        assertEquals(d, docs.findById(d.id()).orElseThrow());
    }

    @Test
    void findByOwner_isNewestFirst_andNeverReturnsOtherUsersDocuments() {
        Instant t = Instant.now();
        DocumentRecord older = doc(alice.id(), "old.pdf", t.minusSeconds(60));
        DocumentRecord newer = doc(alice.id(), "new.pdf", t);
        DocumentRecord bobs = doc(bob.id(), "bob.pdf", t);
        docs.save(older);
        docs.save(newer);
        docs.save(bobs);
        assertEquals(List.of(newer.id(), older.id()),
                docs.findByOwner(alice.id()).stream().map(DocumentRecord::id).toList());
        assertEquals(List.of(bobs.id()), docs.findByOwner(bob.id()).stream().map(DocumentRecord::id).toList());
    }

    @Test
    void delete_removesOnlyThatDocument() {
        DocumentRecord a = doc(alice.id(), "a.pdf", Instant.now());
        DocumentRecord b = doc(alice.id(), "b.pdf", Instant.now());
        docs.save(a);
        docs.save(b);
        assertTrue(docs.delete(a.id()));
        assertFalse(docs.delete(a.id()));
        assertTrue(docs.findById(a.id()).isEmpty());
        assertTrue(docs.findById(b.id()).isPresent());
    }

    @Test
    void documentOfAnUnknownOwner_isRefusedByTheForeignKey() {
        DocumentRecord orphan = doc(UUID.randomUUID().toString(), "x.pdf", Instant.now());
        assertThrows(RuntimeException.class, () -> docs.save(orphan));
        assertTrue(docs.findById(orphan.id()).isEmpty());
    }
}
