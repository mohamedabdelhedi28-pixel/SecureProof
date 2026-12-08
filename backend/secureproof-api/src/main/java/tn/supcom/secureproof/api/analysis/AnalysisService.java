package tn.supcom.secureproof.api.analysis;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.secureproof.api.engine.MarkingKeys;
import tn.supcom.secureproof.api.engine.PdfEngine;
import tn.supcom.secureproof.api.integrity.DocumentProtectionService;
import tn.supcom.secureproof.api.integrity.IntegrityKeyRing;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.storage.StorageIntegrityException;
import tn.supcom.secureproof.api.store.AnalysisRecord;
import tn.supcom.secureproof.api.store.AnalysisRepository;
import tn.supcom.secureproof.api.store.DistributionRecord;
import tn.supcom.secureproof.api.store.DistributionRepository;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.VerificationStatus;
import tn.supcom.secureproof.engine.EngineProtocol;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Investigation of a suspect PDF (cahier conceptuel §4.5.3, EF-17, EF-T4).
 *
 * 1. integrity check (hidden UUID, HMAC of the reference, SHA-256), recorded in the
 *    verification history like any other; 2. candidate distributions: those of the identified
 *    document, otherwise the most recent ones (or those of a document named by the analyst);
 *    3. the isolated engine scores the watermark and fingerprint of each candidate;
 *    4. correlation and classification ({@link Attribution}); 5. PDF report stored, its
 *    SHA-256 sealed with HMAC and recorded (SEC-NR-02).
 */
@ApplicationScoped
public class AnalysisService {

    /** One worker run per batch of {@link EngineProtocol#MAX_CANDIDATES}: bounded (SEC-RES-02). */
    public static final int MAX_CANDIDATES = 5 * EngineProtocol.MAX_CANDIDATES;

    @Inject DocumentProtectionService protection;
    @Inject PdfEngine engine;
    @Inject DistributionRepository distributions;
    @Inject UserRepository users;
    @Inject IntegrityKeyRing keys;
    @Inject PdfStorage storage;
    @Inject AnalysisRepository analyses;

    public AnalysisService() {
        // for CDI
    }

    /** For tests. */
    public AnalysisService(DocumentProtectionService protection, PdfEngine engine, DistributionRepository distributions,
                           UserRepository users, IntegrityKeyRing keys, PdfStorage storage, AnalysisRepository analyses) {
        this.protection = protection;
        this.engine = engine;
        this.distributions = distributions;
        this.users = users;
        this.keys = keys;
        this.storage = storage;
        this.analyses = analyses;
    }

    public record Suspect(DistributionRecord distribution, String recipientEmail, double z, int agreement,
                          long downloads, Attribution.Evidence evidence) {}

    public record HistoryLine(Instant distributedAt, String recipientEmail, boolean revoked, long downloads) {}

    public record Findings(String analysisId, String analystId, Instant analyzedAt, String submittedSha256,
                           long sizeBytes, VerificationStatus integrity, String documentId, String filename,
                           List<String> techniques, boolean referenceTampered, int candidatesExamined,
                           boolean truncated, int images, List<Suspect> suspects, List<HistoryLine> history,
                           Attribution.Result attribution) {}

    public record Outcome(AnalysisRecord record, Findings findings) {}

    /**
     * @param restrictToDocument compare only with this document's distributions (useful when
     *                           the hidden identifier was destroyed), or null
     * @throws PdfEngine.Rejected / Busy / Failure from the engine
     */
    public Outcome analyse(String analystId, byte[] suspect, String restrictToDocument) {
        DocumentProtectionService.Outcome integrity = protection.verify(analystId, suspect);
        String sha = integrity.record().submittedSha256();
        Optional<DocumentRecord> identified = integrity.document();
        boolean tampered = integrity.referenceTampered();

        List<DistributionRecord> candidates;
        if (restrictToDocument != null) {
            candidates = distributions.findByDocument(restrictToDocument);
        } else if (identified.isPresent()) {
            candidates = distributions.findByDocument(identified.get().id());
        } else {
            candidates = distributions.findRecent(MAX_CANDIDATES + 1);
        }
        boolean truncated = candidates.size() > MAX_CANDIDATES;
        if (truncated) candidates = candidates.subList(0, MAX_CANDIDATES);

        // a row with an unknown key version or a malformed fingerprint was altered
        List<DistributionRecord> usable = new ArrayList<>();
        List<MarkingKeys> markingKeys = new ArrayList<>();
        for (DistributionRecord d : candidates) {
            try {
                markingKeys.add(keys.markingKeys(d.hmacKeyVersion(), d.id(), MarkingKeys.parseFingerprint(d.fingerprintId())));
                usable.add(d);
            } catch (IllegalArgumentException e) {
                tampered = true;
            }
        }

        List<PdfEngine.Score> scores = new ArrayList<>();
        int images = 0;
        for (int from = 0; from < usable.size(); from += EngineProtocol.MAX_CANDIDATES) {
            PdfEngine.Detected detected = engine.detect(suspect,
                    markingKeys.subList(from, Math.min(usable.size(), from + EngineProtocol.MAX_CANDIDATES)));
            scores.addAll(detected.scores());
            images = detected.images();
        }

        List<Suspect> suspects = new ArrayList<>();
        for (int i = 0; i < usable.size(); i++) {
            DistributionRecord d = usable.get(i);
            PdfEngine.Score score = scores.get(i);
            boolean exact = d.copySha256().equals(sha);
            if (!score.watermark() && !score.fingerprint() && !exact) continue;
            boolean sealValid = protection.distributionSealIsValid(d);
            tampered |= !sealValid;
            // an identified document has passed its own HMAC check
            boolean uuidMatches = identified.map(doc -> doc.id().equals(d.documentId())).orElse(false);
            Attribution.Evidence evidence = new Attribution.Evidence(d.id(), score.watermark(), score.fingerprint(),
                    exact, sealValid, uuidMatches);
            long downloads = distributions.downloadCounts(d.documentId()).getOrDefault(d.id(), 0L);
            suspects.add(new Suspect(d, email(d.recipientId()), score.z(), score.agreement(), downloads, evidence));
        }
        Attribution.Result attribution = Attribution.classify(suspects.stream().map(Suspect::evidence).toList(),
                identified.isPresent(), integrity.conflictingIds());

        String documentId = identified.map(DocumentRecord::id).orElse(null);
        List<HistoryLine> history = new ArrayList<>();
        if (documentId != null) {
            Map<String, Long> counts = distributions.downloadCounts(documentId);
            distributions.findByDocument(documentId).forEach(d -> history.add(new HistoryLine(
                    d.distributedAt(), email(d.recipientId()), !d.active(), counts.getOrDefault(d.id(), 0L))));
        }

        Findings findings = new Findings(UUID.randomUUID().toString(), analystId,
                Instant.now().truncatedTo(ChronoUnit.MICROS), sha, suspect.length, integrity.record().status(),
                documentId, identified.map(DocumentRecord::filename).orElse(null),
                integrity.techniques().stream().map(Enum::name).toList(), tampered, usable.size(), truncated,
                images, suspects, history, attribution);
        return new Outcome(store(findings, integrity.record().id()), findings);
    }

    private AnalysisRecord store(Findings f, String verificationId) {
        byte[] report = InvestigationReport.render(f);
        String reportSha = DocumentProtectionService.sha256Hex(report);
        String distributionId = f.attribution().suspects().size() == 1 ? f.attribution().suspects().getFirst() : null;
        String confidence = f.attribution().confidence().name();
        IntegrityKeyRing.Seal seal = keys.seal(new IntegrityKeyRing.AnalysisAssociation(f.analysisId(),
                f.analystId(), f.submittedSha256(), confidence, distributionId, reportSha, f.analyzedAt().toString()));
        String key = storage.store(report);
        try {
            AnalysisRecord record = new AnalysisRecord(f.analysisId(), f.analystId(), f.analyzedAt(),
                    f.submittedSha256(), verificationId, f.integrity().name(), confidence, f.documentId(),
                    distributionId, reportSha, key, seal.hmacHex(), seal.keyVersion());
            analyses.save(record);
            return record;
        } catch (RuntimeException e) {
            storage.delete(key);
            throw e;
        }
    }

    /** HMAC of the stored result: a "probable" turned into "confirmed" in the database is detected. */
    public boolean sealIsValid(AnalysisRecord a) {
        return keys.verify(new IntegrityKeyRing.AnalysisAssociation(a.id(), a.performedBy(), a.submittedSha256(),
                a.confidence(), a.distributionId(), a.reportSha256(), a.analyzedAt().toString()),
                a.hmacKeyVersion(), a.associationHmac());
    }

    /** @return the report, or empty if the record or the stored file was altered (T-04) */
    public Optional<byte[]> report(AnalysisRecord a) {
        if (!sealIsValid(a)) return Optional.empty();
        byte[] pdf;
        try {
            pdf = storage.read(a.reportStorageKey());
        } catch (StorageIntegrityException e) {
            return Optional.empty();
        }
        return DocumentProtectionService.sha256Hex(pdf).equals(a.reportSha256()) ? Optional.of(pdf) : Optional.empty();
    }

    private String email(String userId) {
        return users.findById(userId).map(UserAccount::email).orElse("compte inconnu");
    }
}
