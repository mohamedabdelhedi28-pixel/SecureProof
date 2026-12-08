package tn.supcom.secureproof.api.distribution;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.api.engine.MarkingKeys;
import tn.supcom.secureproof.api.engine.PdfEngine;
import tn.supcom.secureproof.api.integrity.DocumentProtectionService;
import tn.supcom.secureproof.api.integrity.DocumentProtectionServiceTest.Dists;
import tn.supcom.secureproof.api.integrity.DocumentProtectionServiceTest.Docs;
import tn.supcom.secureproof.api.integrity.DocumentProtectionServiceTest.FakeEngine;
import tn.supcom.secureproof.api.integrity.IntegrityKeyRing;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.store.DistributionRecord;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.VerificationRecord;
import tn.supcom.secureproof.api.store.VerificationRepository;
import tn.supcom.secureproof.api.store.VerificationStatus;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** EF-11 .. EF-16, EF-T3: the distribution rules, with a fake engine. */
class DistributionServiceTest {

    @TempDir
    Path dir;

    private FakeEngine engine;
    private Docs docs;
    private Dists dists;
    private PdfStorage storage;
    private IntegrityKeyRing ring;
    private DocumentProtectionService protection;
    private DistributionService service;
    private final Map<String, UserAccount> accounts = new HashMap<>();
    private DocumentRecord doc;

    static byte[] key(int fill) {
        byte[] k = new byte[32];
        Arrays.fill(k, (byte) fill);
        return k;
    }

    private String account(UserRole role, boolean enabled) {
        String id = UUID.randomUUID().toString();
        accounts.put(id, new UserAccount(id, id + "@test", "hash", role, enabled, Instant.now()));
        return id;
    }

    @BeforeEach
    void setUp() {
        engine = new FakeEngine();
        docs = new Docs();
        dists = new Dists();
        storage = new PdfStorage(dir);
        ring = new IntegrityKeyRing(1, Map.of(1, key(7)));
        List<VerificationRecord> history = new ArrayList<>();
        VerificationRepository verifications = new VerificationRepository() {
            public void save(VerificationRecord v) { history.add(v); }
            public List<VerificationRecord> findByDocument(String id) { return List.of(); }
        };
        protection = new DocumentProtectionService(engine, docs, verifications, storage, ring, dists);
        service = new DistributionService(engine, dists, new Users(), storage, ring, protection);
        doc = protection.importDocument("owner-1", "rapport.pdf", "%PDF-1.7 original".getBytes(StandardCharsets.US_ASCII));
    }

    private long files() throws Exception {
        try (var s = Files.list(dir)) {
            return s.count();
        }
    }

    @Test
    void eachRecipientGetsAnIndividualSealedCopy() {
        String a = account(UserRole.DESTINATAIRE, true), b = account(UserRole.DESTINATAIRE, true);
        List<DistributionRecord> created = service.distribute(doc, "owner-1", List.of(a, b));

        assertEquals(2, created.size());
        assertEquals(List.of(a, b), created.stream().map(DistributionRecord::recipientId).toList());
        assertEquals(2, new HashSet<>(created.stream().map(DistributionRecord::fingerprintId).toList()).size());
        assertEquals(2, new HashSet<>(created.stream().map(DistributionRecord::copySha256).toList()).size());
        for (DistributionRecord d : created) {
            assertTrue(d.fingerprintId().matches("[0-9a-f]{16}"));
            byte[] copy = storage.read(d.copyStorageKey());
            assertEquals(DocumentProtectionService.sha256Hex(copy), d.copySha256()); // EF-14
            assertTrue(service.sealIsValid(d));                                       // EF-T3
            // the copy carries the marks derived from the key ring for THIS distribution
            MarkingKeys expected = ring.markingKeys(d.hmacKeyVersion(), d.id(), MarkingKeys.parseFingerprint(d.fingerprintId()));
            assertTrue(engine.detect(copy, List.of(expected)).scores().getFirst().watermark());
        }
        assertEquals(created, List.copyOf(dists.byId.values()));
    }

    @Test
    void seedsAreSecretPerDistribution_andDependOnTheKey() {
        MarkingKeys k1 = ring.markingKeys(1, "dist-1", 42), k2 = ring.markingKeys(1, "dist-2", 42);
        assertFalse(Arrays.equals(k1.wmSeed(), k2.wmSeed()));
        assertFalse(Arrays.equals(k1.wmSeed(), k1.fpSeed()));
        assertEquals(k1, ring.markingKeys(1, "dist-1", 42)); // recomputable for detection
        MarkingKeys other = new IntegrityKeyRing(1, Map.of(1, key(9))).markingKeys(1, "dist-1", 42);
        assertFalse(Arrays.equals(k1.wmSeed(), other.wmSeed()));
        assertThrows(IllegalArgumentException.class, () -> ring.markingKeys(2, "dist-1", 42));
        assertFalse(k1.toString().contains(java.util.HexFormat.of().formatHex(k1.wmSeed())));
    }

    @Test
    void invalidRecipientsAreRefused() {
        String ok = account(UserRole.DESTINATAIRE, true);
        List<List<String>> bad = List.of(
                List.of(),
                List.of(UUID.randomUUID().toString()),                 // unknown
                List.of(account(UserRole.DESTINATAIRE, false)),        // disabled
                List.of(account(UserRole.EMETTEUR, true)),             // wrong role
                List.of(account(UserRole.ANALYSTE, true)),
                List.of(ok, ok));                                      // duplicate
        for (List<String> ids : bad) {
            DistributionService.Refused e = assertThrows(DistributionService.Refused.class,
                    () -> service.distribute(doc, "owner-1", ids), ids.toString());
            assertEquals(DistributionService.Refused.Reason.INVALID_RECIPIENTS, e.reason());
        }
        List<String> tooMany = new ArrayList<>();
        for (int i = 0; i <= DistributionService.MAX_RECIPIENTS; i++) tooMany.add(account(UserRole.DESTINATAIRE, true));
        assertThrows(DistributionService.Refused.class, () -> service.distribute(doc, "owner-1", tooMany));
        assertEquals(0, engine.markCalls);
        assertTrue(dists.byId.isEmpty());
    }

    @Test
    void secondActiveCopyForTheSameRecipientIsRefused_untilRevoked() {
        String a = account(UserRole.DESTINATAIRE, true);
        DistributionRecord first = service.distribute(doc, "owner-1", List.of(a)).getFirst();
        DistributionService.Refused e = assertThrows(DistributionService.Refused.class,
                () -> service.distribute(doc, "owner-1", List.of(a)));
        assertEquals(DistributionService.Refused.Reason.ALREADY_DISTRIBUTED, e.reason());

        assertTrue(service.revoke(first, "owner-1"));
        assertFalse(service.revoke(dists.findById(first.id()).orElseThrow(), "owner-1")); // only once
        assertEquals(1, service.distribute(doc, "owner-1", List.of(a)).size());
    }

    @Test
    void failureOnTheSecondCopy_recordsNothing_andLeavesNoOrphanFile() throws Exception {
        long before = files();
        engine.failMarkAt = 2;
        String a = account(UserRole.DESTINATAIRE, true), b = account(UserRole.DESTINATAIRE, true);
        assertThrows(PdfEngine.Failure.class, () -> service.distribute(doc, "owner-1", List.of(a, b)));
        assertTrue(dists.byId.isEmpty());
        assertEquals(before, files());

        engine.failMarkAt = 0;
        dists.failOnSave = true;
        assertThrows(IllegalStateException.class, () -> service.distribute(doc, "owner-1", List.of(a, b)));
        assertEquals(before, files());
    }

    @Test
    void tamperedDocumentReference_orSwappedProtectedFile_isNeverDistributed() {
        String a = account(UserRole.DESTINATAIRE, true);
        DocumentRecord.Protection p = doc.protection();
        DocumentRecord forged = new DocumentRecord(doc.id(), doc.ownerId(), doc.filename(), doc.originalSha256(),
                doc.sizeBytes(), doc.storageKey(), doc.uploadedAt(), new DocumentRecord.Protection(p.embeddedId(),
                "0".repeat(64), p.protectedStorageKey(), p.techniques(), p.associationHmac(), p.hmacKeyVersion()));
        assertEquals(DistributionService.Refused.Reason.REFERENCE_TAMPERED, assertThrows(DistributionService.Refused.class,
                () -> service.distribute(forged, "owner-1", List.of(a))).reason());

        // the protected file is replaced on disk, the database is intact
        try {
            Files.writeString(dir.resolve(p.protectedStorageKey() + ".pdf"), "%PDF-1.7 swapped");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        assertEquals(DistributionService.Refused.Reason.REFERENCE_TAMPERED, assertThrows(DistributionService.Refused.class,
                () -> service.distribute(doc, "owner-1", List.of(a))).reason());
        assertEquals(0, engine.markCalls);
    }

    @Test
    void download_servesTheCopy_recordsIt_andStopsAfterRevocation() {
        String a = account(UserRole.DESTINATAIRE, true);
        DistributionRecord d = service.distribute(doc, "owner-1", List.of(a)).getFirst();

        DistributionService.Download first = service.download(d, a);
        DistributionService.Download.Copy copy = assertInstanceOf(DistributionService.Download.Copy.class, first);
        assertArrayEquals(storage.read(d.copyStorageKey()), copy.pdf());
        assertEquals(1, dists.downloadCounts(doc.id()).get(d.id()));

        service.revoke(d, "owner-1");
        DistributionRecord revoked = dists.findById(d.id()).orElseThrow();
        assertFalse(revoked.active());
        assertInstanceOf(DistributionService.Download.Revoked.class, service.download(revoked, a));
        assertEquals(1, dists.downloads.size());
        // still on record and still verifiable: revocation does not erase evidence
        assertTrue(service.sealIsValid(revoked));
    }

    @Test
    void reassigningACopyInTheDatabase_isDetected() {
        String a = account(UserRole.DESTINATAIRE, true), mallory = account(UserRole.DESTINATAIRE, true);
        DistributionRecord d = service.distribute(doc, "owner-1", List.of(a)).getFirst();
        DistributionRecord reassigned = new DistributionRecord(d.id(), d.documentId(), mallory, d.distributedBy(),
                d.fingerprintId(), d.copySha256(), d.copyStorageKey(), d.distributedAt(), null, null,
                d.associationHmac(), d.hmacKeyVersion());
        assertFalse(service.sealIsValid(reassigned));
        assertInstanceOf(DistributionService.Download.Tampered.class, service.download(reassigned, mallory));
        assertTrue(dists.downloads.isEmpty());
    }

    @Test
    void verifyingAnExactCopy_namesItsDistribution() {
        String a = account(UserRole.DESTINATAIRE, true);
        DistributionRecord d = service.distribute(doc, "owner-1", List.of(a)).getFirst();
        DocumentProtectionService.Outcome o = protection.verify("analyst", storage.read(d.copyStorageKey()));
        assertEquals(VerificationStatus.INTACT, o.record().status());
        assertEquals(Optional.of(d.id()), o.distribution().map(DistributionRecord::id));
    }

    @Test
    void retireAll_revokesActiveDistributions_andDeletesTheCopies() {
        String a = account(UserRole.DESTINATAIRE, true), b = account(UserRole.DESTINATAIRE, true);
        List<DistributionRecord> created = service.distribute(doc, "owner-1", List.of(a, b));
        service.revoke(created.getFirst(), "owner-1");
        assertEquals(1, service.retireAll(doc.id(), "admin"));
        assertTrue(dists.byId.values().stream().noneMatch(DistributionRecord::active));
        assertEquals(2, dists.byId.size()); // kept as evidence
        for (DistributionRecord d : created) {
            assertThrows(RuntimeException.class, () -> storage.read(d.copyStorageKey()));
        }
    }

    final class Users implements UserRepository {
        public Optional<UserAccount> findById(String id) { return Optional.ofNullable(accounts.get(id)); }
        public Optional<UserAccount> findByEmail(String e) { return Optional.empty(); }
        public List<UserAccount> findAll() { return List.copyOf(accounts.values()); }
        public void insert(UserAccount a) { accounts.put(a.id(), a); }
        public UserAccount update(UserAccount a) { accounts.put(a.id(), a); return a; }
        public long lockAndCountEnabledAdmins() { return 0; }
        public boolean anyAdmin() { return false; }
    }
}
