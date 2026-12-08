package tn.supcom.secureproof.api.analysis;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.api.analysis.Attribution.Confidence;
import tn.supcom.secureproof.api.distribution.DistributionService;
import tn.supcom.secureproof.api.engine.ProcessPdfEngine;
import tn.supcom.secureproof.api.integrity.DocumentProtectionService;
import tn.supcom.secureproof.api.integrity.DocumentProtectionServiceTest.Dists;
import tn.supcom.secureproof.api.integrity.DocumentProtectionServiceTest.Docs;
import tn.supcom.secureproof.api.integrity.DocumentProtectionServiceTest.FakeEngine;
import tn.supcom.secureproof.api.integrity.IntegrityKeyRing;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.store.AnalysisRecord;
import tn.supcom.secureproof.api.store.AnalysisRepository;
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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** EF-17 / EF-T4 / SEC-NR-02: correlation, report and its integrity, with a fake engine. */
class AnalysisServiceTest {

    @TempDir
    Path dir;

    private FakeEngine engine;
    private Dists dists;
    private PdfStorage storage;
    private DocumentProtectionService protection;
    private AnalysisService service;
    private final Map<String, UserAccount> accounts = new HashMap<>();
    private final Map<String, AnalysisRecord> analyses = new HashMap<>();
    private DocumentRecord doc;
    private DistributionRecord alice;
    private DistributionRecord bob;

    @BeforeEach
    void setUp() {
        engine = new FakeEngine();
        Docs docs = new Docs();
        dists = new Dists();
        storage = new PdfStorage(dir);
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) 5);
        IntegrityKeyRing ring = new IntegrityKeyRing(1, Map.of(1, key));
        VerificationRepository verifications = new VerificationRepository() {
            public void save(VerificationRecord v) { }
            public List<VerificationRecord> findByDocument(String id) { return List.of(); }
        };
        UserRepository users = new Users();
        AnalysisRepository repo = new AnalysisRepository() {
            public void save(AnalysisRecord a) { analyses.put(a.id(), a); }
            public Optional<AnalysisRecord> findById(String id) { return Optional.ofNullable(analyses.get(id)); }
            public List<AnalysisRecord> findRecent() { return List.copyOf(analyses.values()); }
        };
        protection = new DocumentProtectionService(engine, docs, verifications, storage, ring, dists);
        DistributionService distribution = new DistributionService(engine, dists, users, storage, ring, protection);
        service = new AnalysisService(protection, engine, dists, users, ring, storage, repo);
        doc = protection.importDocument("owner", "contrat (v2).pdf", "%PDF-1.7 original".getBytes(StandardCharsets.US_ASCII));
        List<DistributionRecord> created = distribution.distribute(doc, "owner",
                List.of(account("alice@x.tn"), account("bob@x.tn")));
        alice = created.get(0);
        bob = created.get(1);
    }

    private String account(String email) {
        String id = UUID.randomUUID().toString();
        accounts.put(id, new UserAccount(id, email, "hash", UserRole.DESTINATAIRE, true, Instant.now()));
        return id;
    }

    private byte[] copyOf(DistributionRecord d) {
        return storage.read(d.copyStorageKey());
    }

    /** The same copy re-saved: other bytes, same marks, and (unless dropped) same hidden id. */
    private byte[] altered(DistributionRecord d, boolean keepUuid, boolean keepMarks) {
        String original = new String(copyOf(d), StandardCharsets.US_ASCII);
        String changed = original + " resaved " + keepUuid + keepMarks;
        if (keepUuid) engine.idsByContent.put(changed, engine.idsByContent.get(original));
        if (keepMarks) engine.marksByContent.put(changed, engine.marksByContent.get(original));
        return changed.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void alteredCopyWithUuidAndFingerprint_isConfirmed_forTheRightRecipient() {
        AnalysisService.Outcome o = service.analyse("analyst", altered(alice, true, true), null);
        assertEquals(VerificationStatus.MODIFIED, o.findings().integrity());
        assertEquals(Confidence.CONFIRMED, o.findings().attribution().confidence());
        assertEquals(alice.id(), o.record().distributionId());
        assertEquals("alice@x.tn", o.findings().suspects().getFirst().recipientEmail());
        assertEquals(2, o.findings().candidatesExamined());
        assertEquals(2, o.findings().history().size());
        assertTrue(service.sealIsValid(o.record()));
    }

    @Test
    void uuidDestroyedButMarksKept_isProbable() {
        AnalysisService.Outcome o = service.analyse("analyst", altered(bob, false, true), null);
        assertEquals(VerificationStatus.NOT_EXTRACTABLE, o.findings().integrity());
        assertEquals(Confidence.PROBABLE, o.findings().attribution().confidence());
        assertEquals(bob.id(), o.record().distributionId());
        assertEquals(Confidence.PROBABLE, service.analyse("analyst", altered(bob, false, true), doc.id())
                .findings().attribution().confidence());
    }

    @Test
    void marksDestroyed_isInconclusive_andNamesNobody() {
        AnalysisService.Outcome o = service.analyse("analyst", altered(alice, true, false), null);
        assertEquals(Confidence.INCONCLUSIVE, o.findings().attribution().confidence());
        assertNull(o.record().distributionId());
        assertTrue(o.findings().suspects().isEmpty());
    }

    @Test
    void reassignedDistribution_isNeverConfirmed() {
        byte[] leaked = altered(alice, true, true);
        dists.byId.put(alice.id(), new DistributionRecord(alice.id(), alice.documentId(), bob.recipientId(),
                alice.distributedBy(), alice.fingerprintId(), alice.copySha256(), alice.copyStorageKey(),
                alice.distributedAt(), null, null, alice.associationHmac(), alice.hmacKeyVersion()));
        AnalysisService.Outcome o = service.analyse("analyst", leaked, null);
        assertEquals(Confidence.INCONCLUSIVE, o.findings().attribution().confidence());
        assertTrue(o.findings().referenceTampered());
        assertNull(o.record().distributionId());
    }

    @Test
    void report_isServedOnlyIfNeitherTheRecordNorTheFileChanged() throws Exception {
        AnalysisRecord a = service.analyse("analyst", altered(bob, false, true), null).record();
        byte[] report = service.report(a).orElseThrow();
        assertEquals(a.reportSha256(), DocumentProtectionService.sha256Hex(report));

        AnalysisRecord upgraded = new AnalysisRecord(a.id(), a.performedBy(), a.analyzedAt(), a.submittedSha256(),
                a.verificationId(), a.integrityStatus(), "CONFIRMED", a.documentId(), a.distributionId(),
                a.reportSha256(), a.reportStorageKey(), a.associationHmac(), a.hmacKeyVersion());
        assertFalse(service.sealIsValid(upgraded));
        assertTrue(service.report(upgraded).isEmpty());

        Files.writeString(dir.resolve(a.reportStorageKey() + ".pdf"), "%PDF-1.7 forged report");
        assertTrue(service.report(a).isEmpty());
    }

    /** The hand-written report PDF is accepted by the real, strict PDF validator. */
    @Test
    void reportIsAValidPdf() {
        String jar = System.getProperty("secureproof.test.worker-jar");
        assumeTrue(jar != null && Files.isRegularFile(Path.of(jar)), "worker jar not packaged");
        byte[] report = service.report(service.analyse("analyst", altered(alice, true, true), null).record()).orElseThrow();
        SimplePdf many = new SimplePdf();
        for (int i = 0; i < 200; i++) many.line("ligne " + i + " (parenthèses \\ échappées) 🔒 " + "mot ".repeat(i % 40));
        String java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java").toString();
        ProcessPdfEngine real = new ProcessPdfEngine(new ProcessPdfEngine.Config(Path.of(java), Path.of(jar), dir,
                List.of(), Duration.ofSeconds(60), 1, 1, Duration.ofSeconds(60)));
        assertEquals(1, real.extract(report).pages() > 0 ? 1 : 0);
        assertTrue(real.extract(many.toBytes()).pages() > 1);
    }

    final class Users implements UserRepository {
        public Optional<UserAccount> findById(String id) { return Optional.ofNullable(accounts.get(id)); }
        public Optional<UserAccount> findByEmail(String e) { return Optional.empty(); }
        public List<UserAccount> findAll() { return new ArrayList<>(accounts.values()); }
        public void insert(UserAccount a) { accounts.put(a.id(), a); }
        public UserAccount update(UserAccount a) { accounts.put(a.id(), a); return a; }
        public long lockAndCountEnabledAdmins() { return 0; }
        public boolean anyAdmin() { return false; }
    }
}
