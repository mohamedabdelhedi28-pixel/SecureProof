package tn.supcom.secureproof.api.integrity;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tn.supcom.secureproof.api.engine.MarkingKeys;
import tn.supcom.secureproof.api.engine.PdfEngine;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.store.DistributionRecord;
import tn.supcom.secureproof.api.store.DistributionRepository;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.DocumentRepository;
import tn.supcom.secureproof.api.store.VerificationRecord;
import tn.supcom.secureproof.api.store.VerificationRepository;
import tn.supcom.secureproof.api.store.VerificationStatus;
import tn.supcom.secureproof.engine.EngineProtocol.Rejection;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** EF-05..10 / SEC-INT-01..04: the decision logic, with a fake engine. */
public class DocumentProtectionServiceTest {

    @TempDir
    Path dir;

    private FakeEngine engine;
    private Docs docs;
    private List<VerificationRecord> history;
    private PdfStorage storage;
    private DocumentProtectionService service;
    private Dists dists;

    private static final byte[] ORIGINAL = "%PDF-1.7 original".getBytes(StandardCharsets.US_ASCII);

    @BeforeEach
    void setUp() {
        engine = new FakeEngine();
        docs = new Docs();
        history = new ArrayList<>();
        VerificationRepository verifications = new VerificationRepository() {
            public void save(VerificationRecord v) { history.add(v); }
            public List<VerificationRecord> findByDocument(String id) {
                return history.stream().filter(v -> id.equals(v.documentId())).toList();
            }
        };
        storage = new PdfStorage(dir);
        dists = new Dists();
        service = new DocumentProtectionService(engine, docs, verifications, storage,
                new IntegrityKeyRing(1, Map.of(1, IntegrityKeyRingTest.key(7))), dists);
    }

    private DocumentRecord importOne() {
        return service.importDocument("owner-1", "rapport.pdf", ORIGINAL);
    }

    @Test
    void import_hidesARandomV4Id_storesBothVersions_andSealsTheAssociation() {
        DocumentRecord d = importOne();
        DocumentRecord.Protection p = d.protection();
        assertEquals(4, UUID.fromString(p.embeddedId()).version());
        assertEquals(p.embeddedId(), engine.lastProtectedId.toString());
        assertEquals(DocumentProtectionService.sha256Hex(ORIGINAL), d.originalSha256());
        assertArrayEquals(ORIGINAL, storage.read(d.storageKey()));
        assertArrayEquals(engine.output(engine.lastProtectedId), storage.read(p.protectedStorageKey()));
        assertEquals(DocumentProtectionService.sha256Hex(engine.output(engine.lastProtectedId)), p.protectedSha256());
        assertEquals("PDFSTEG,OPAC", p.techniques());
        assertEquals(1, p.hmacKeyVersion());
        assertTrue(service.sealIsValid(d));
    }

    @Test
    void rejectedImport_storesNothing() throws Exception {
        engine.reject = Rejection.JAVASCRIPT;
        assertThrows(PdfEngine.Rejected.class, this::importOne);
        assertTrue(docs.byId.isEmpty());
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void failedSave_leavesNoOrphanFile() throws Exception {
        docs.failOnSave = true;
        assertThrows(IllegalStateException.class, this::importOne);
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void deliveredFile_isIntact() {
        DocumentRecord d = importOne();
        DocumentProtectionService.Outcome o = service.verify("analyst", storage.read(d.protection().protectedStorageKey()));
        assertEquals(VerificationStatus.INTACT, o.record().status());
        assertEquals(d.id(), o.record().documentId());
        assertEquals(d.protection().embeddedId(), o.record().extractedId());
        assertFalse(o.referenceTampered());
        assertEquals(List.of(o.record()), history);
    }

    @Test
    void changedFileStillCarryingTheId_isModified() {
        DocumentRecord d = importOne();
        byte[] changed = (new String(storage.read(d.protection().protectedStorageKey()), StandardCharsets.US_ASCII)
                + " edited").getBytes(StandardCharsets.US_ASCII);
        engine.idsByContent.put(new String(changed, StandardCharsets.US_ASCII),
                Map.of(Technique.PDFSTEG, UUID.fromString(d.protection().embeddedId())));
        assertEquals(VerificationStatus.MODIFIED, service.verify("analyst", changed).record().status());
    }

    @Test
    void twoTechniquesGivingTwoDifferentIds_isModified() {
        DocumentRecord d = importOne();
        byte[] protectedPdf = storage.read(d.protection().protectedStorageKey());
        engine.idsByContent.put(new String(protectedPdf, StandardCharsets.US_ASCII), Map.of(
                Technique.PDFSTEG, UUID.fromString(d.protection().embeddedId()),
                Technique.OPAC, UUID.randomUUID()));
        assertEquals(VerificationStatus.MODIFIED, service.verify("analyst", protectedPdf).record().status());
    }

    @Test
    void idOfNoDocument_isUnknown() {
        byte[] foreign = "%PDF-1.7 foreign".getBytes(StandardCharsets.US_ASCII);
        engine.idsByContent.put(new String(foreign, StandardCharsets.US_ASCII), Map.of(Technique.OPAC, UUID.randomUUID()));
        DocumentProtectionService.Outcome o = service.verify("analyst", foreign);
        assertEquals(VerificationStatus.UNKNOWN_ID, o.record().status());
        assertNull(o.record().documentId());
        assertFalse(o.referenceTampered());
    }

    @Test
    void noId_isNotExtractable_neverIntact() {
        importOne();
        DocumentProtectionService.Outcome o = service.verify("analyst", ORIGINAL); // the original carries no id
        assertEquals(VerificationStatus.NOT_EXTRACTABLE, o.record().status());
        assertNull(o.record().extractedId());
    }

    @Test
    void referenceEditedInTheDatabase_isNeverIntact_andRaisesTheAlertFlag() {
        DocumentRecord d = importOne();
        byte[] delivered = storage.read(d.protection().protectedStorageKey());
        // A DBA replaces the reference hash by the hash of a forged file
        DocumentRecord.Protection p = d.protection();
        byte[] forged = "%PDF-1.7 forged".getBytes(StandardCharsets.US_ASCII);
        docs.byId.put(d.id(), new DocumentRecord(d.id(), d.ownerId(), d.filename(), d.originalSha256(), d.sizeBytes(),
                d.storageKey(), d.uploadedAt(), new DocumentRecord.Protection(p.embeddedId(),
                DocumentProtectionService.sha256Hex(forged), p.protectedStorageKey(), p.techniques(),
                p.associationHmac(), p.hmacKeyVersion())));
        engine.idsByContent.put(new String(forged, StandardCharsets.US_ASCII),
                Map.of(Technique.PDFSTEG, UUID.fromString(p.embeddedId())));

        DocumentProtectionService.Outcome forgedCheck = service.verify("analyst", forged);
        assertEquals(VerificationStatus.UNKNOWN_ID, forgedCheck.record().status());
        assertTrue(forgedCheck.referenceTampered());
        assertEquals(VerificationStatus.UNKNOWN_ID, service.verify("analyst", delivered).record().status());
    }

    private DistributionRecord sealedCopy(DocumentRecord d, byte[] copy, IntegrityKeyRing ring) {
        String id = UUID.randomUUID().toString();
        String sha = DocumentProtectionService.sha256Hex(copy);
        Instant at = Instant.parse("2026-12-08T10:15:30.123456Z");
        IntegrityKeyRing.Seal seal = ring.seal(new IntegrityKeyRing.DistributionAssociation(
                id, d.id(), "recipient-1", "0123456789abcdef", sha, at.toString()));
        return new DistributionRecord(id, d.id(), "recipient-1", "owner-1", "0123456789abcdef", sha, "k-" + id,
                at, null, null, seal.hmacHex(), seal.keyVersion());
    }

    @Test
    void exactDistributedCopy_isIntact_andNamesTheDistribution() {
        DocumentRecord d = importOne();
        byte[] copy = engine.mark(storage.read(d.protection().protectedStorageKey()),
                new MarkingKeys(new byte[32], new byte[32], 0x0123456789abcdefL)).pdf();
        DistributionRecord dist = sealedCopy(d, copy, new IntegrityKeyRing(1, Map.of(1, IntegrityKeyRingTest.key(7))));
        dists.saveAll(List.of(dist));

        DocumentProtectionService.Outcome o = service.verify("analyst", copy);
        assertEquals(VerificationStatus.INTACT, o.record().status());
        assertEquals(dist.id(), o.record().distributionId());
        assertEquals(Optional.of(dist), o.distribution());
        assertFalse(o.referenceTampered());
    }

    @Test
    void distributedCopyWithAForgedSeal_isModified_andRaisesTheAlertFlag() {
        DocumentRecord d = importOne();
        byte[] copy = engine.mark(storage.read(d.protection().protectedStorageKey()),
                new MarkingKeys(new byte[32], new byte[32], 1L)).pdf();
        // sealed with a key the server does not have, e.g. a row inserted directly in the DB
        dists.saveAll(List.of(sealedCopy(d, copy, new IntegrityKeyRing(1, Map.of(1, IntegrityKeyRingTest.key(8))))));

        DocumentProtectionService.Outcome o = service.verify("analyst", copy);
        assertEquals(VerificationStatus.MODIFIED, o.record().status());
        assertNull(o.record().distributionId());
        assertTrue(o.referenceTampered());
    }

    @Test
    void rejectedVerification_isNotRecorded() {
        engine.reject = Rejection.EMBEDDED_FILE;
        assertThrows(PdfEngine.Rejected.class, () -> service.verify("analyst", ORIGINAL));
        assertTrue(history.isEmpty());
    }

    // ---- fakes --------------------------------------------------------------------------

    /**
     * "Protects" by appending the id; extracts what was registered for a given content;
     * "marks" by appending the fingerprint (the hidden ids are kept), detects exact keys.
     */
    public static final class FakeEngine implements PdfEngine {
        public Rejection reject;
        public UUID lastProtectedId;
        /** Fail the n-th mark call (1-based), 0 = never. */
        public int failMarkAt;
        public int markCalls;
        public final Map<String, Map<Technique, UUID>> idsByContent = new HashMap<>();
        public final Map<String, MarkingKeys> marksByContent = new HashMap<>();

        public byte[] output(UUID id) {
            return ("%PDF-1.7 protected " + id).getBytes(StandardCharsets.US_ASCII);
        }

        @Override
        public Protected protect(byte[] pdf, UUID id) {
            if (reject != null) throw new Rejected(reject);
            lastProtectedId = id;
            byte[] out = output(id);
            idsByContent.put(new String(out, StandardCharsets.US_ASCII), Map.of(Technique.PDFSTEG, id, Technique.OPAC, id));
            return new Protected(out, 1, EnumSet.of(Technique.OPAC, Technique.PDFSTEG));
        }

        @Override
        public Extracted extract(byte[] pdf) {
            if (reject != null) throw new Rejected(reject);
            Map<Technique, UUID> ids = idsByContent.getOrDefault(new String(pdf, StandardCharsets.US_ASCII), Map.of());
            return new Extracted(1, ids.isEmpty() ? Map.of() : new EnumMap<>(ids));
        }

        @Override
        public Marked mark(byte[] pdf, MarkingKeys keys) {
            if (reject != null) throw new Rejected(reject);
            if (++markCalls == failMarkAt) throw new Failure("worker crashed");
            String in = new String(pdf, StandardCharsets.US_ASCII);
            String out = in + " marked " + keys.fingerprintHex();
            idsByContent.put(out, idsByContent.getOrDefault(in, Map.of()));
            marksByContent.put(out, keys);
            return new Marked(out.getBytes(StandardCharsets.US_ASCII), 1, 1);
        }

        @Override
        public Detected detect(byte[] pdf, List<MarkingKeys> candidates) {
            MarkingKeys present = marksByContent.get(new String(pdf, StandardCharsets.US_ASCII));
            return new Detected(1, present == null ? 0 : 1, candidates.stream()
                    .map(k -> k.equals(present) ? new Score(80.0, 64) : new Score(0.3, 31)).toList());
        }
    }

    /** In-memory distributions, with the same rules as the SQL triggers. */
    public static final class Dists implements DistributionRepository {
        public final Map<String, DistributionRecord> byId = new java.util.LinkedHashMap<>();
        public final List<String[]> downloads = new ArrayList<>();
        public boolean failOnSave;

        public void saveAll(List<DistributionRecord> list) {
            if (failOnSave) throw new IllegalStateException("database down");
            list.forEach(d -> byId.put(d.id(), d));
        }
        public Optional<DistributionRecord> findById(String id) { return Optional.ofNullable(byId.get(id)); }
        public List<DistributionRecord> findByDocument(String doc) { return byId.values().stream().filter(d -> d.documentId().equals(doc)).toList(); }
        public List<DistributionRecord> findRecent(int limit) { return byId.values().stream().limit(limit).toList(); }
        public List<DistributionRecord> findByRecipient(String r) { return byId.values().stream().filter(d -> d.recipientId().equals(r)).toList(); }
        public List<DistributionRecord> findByDocumentAndCopySha(String doc, String sha) {
            return byId.values().stream().filter(d -> d.documentId().equals(doc) && d.copySha256().equals(sha)).toList();
        }
        public List<String> activeRecipients(String doc) {
            return findByDocument(doc).stream().filter(DistributionRecord::active).map(DistributionRecord::recipientId).toList();
        }
        public boolean revoke(String id, String by, Instant at) {
            DistributionRecord d = byId.get(id);
            if (d == null || !d.active()) return false;
            byId.put(id, new DistributionRecord(d.id(), d.documentId(), d.recipientId(), d.distributedBy(), d.fingerprintId(),
                    d.copySha256(), d.copyStorageKey(), d.distributedAt(), at, by, d.associationHmac(), d.hmacKeyVersion()));
            return true;
        }
        public void recordDownload(String id, String distributionId, String by, Instant at) {
            downloads.add(new String[]{id, distributionId, by});
        }
        public Map<String, Long> downloadCounts(String doc) {
            Map<String, Long> out = new HashMap<>();
            downloads.forEach(w -> out.merge(w[1], 1L, Long::sum));
            return out;
        }
    }

    public static final class Docs implements DocumentRepository {
        public final Map<String, DocumentRecord> byId = new HashMap<>();
        public boolean failOnSave;

        public void save(DocumentRecord d) {
            if (failOnSave) throw new IllegalStateException("database down");
            byId.put(d.id(), d);
        }
        public Optional<DocumentRecord> findById(String id) { return Optional.ofNullable(byId.get(id)); }
        public Optional<DocumentRecord> findByEmbeddedId(String eid) {
            return byId.values().stream().filter(d -> d.protection() != null && d.protection().embeddedId().equals(eid)).findFirst();
        }
        public List<DocumentRecord> findByOwner(String owner) { return byId.values().stream().filter(d -> d.ownerId().equals(owner)).toList(); }
        public boolean delete(String id) { return byId.remove(id) != null; }
    }

}
