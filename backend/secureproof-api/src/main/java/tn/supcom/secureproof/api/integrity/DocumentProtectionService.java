package tn.supcom.secureproof.api.integrity;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.secureproof.api.engine.PdfEngine;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.store.DistributionRecord;
import tn.supcom.secureproof.api.store.DistributionRepository;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.DocumentRepository;
import tn.supcom.secureproof.api.store.VerificationRecord;
import tn.supcom.secureproof.api.store.VerificationRepository;
import tn.supcom.secureproof.api.store.VerificationStatus;
import tn.supcom.secureproof.engine.EngineProtocol.Technique;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Protection at import and verification of a submitted file (EF-05..10, SEC-INT-01..04).
 *
 * Import pipeline (cahier des charges §2.3):
 *   1. SHA-256 of the original;  2. random UUID v4 hidden by the isolated engine (which also
 *   validates the PDF);  3. SHA-256 of the protected version;  4. HMAC of the association
 *   with the current integrity key;  5. both files stored, metadata saved.
 *
 * Verification: never INTACT unless an identifier was extracted, the matching reference
 * passes its HMAC check and the SHA-256 is exactly the one of a delivered file — the
 * protected version, or a distributed copy whose own reference passes its HMAC check.
 */
@ApplicationScoped
public class DocumentProtectionService {

    @Inject PdfEngine engine;
    @Inject DocumentRepository documents;
    @Inject VerificationRepository verifications;
    @Inject PdfStorage storage;
    @Inject IntegrityKeyRing keys;
    @Inject DistributionRepository distributions;

    public DocumentProtectionService() {
        // for CDI
    }

    /** For tests. */
    public DocumentProtectionService(PdfEngine engine, DocumentRepository documents,
                                     VerificationRepository verifications, PdfStorage storage,
                                     IntegrityKeyRing keys, DistributionRepository distributions) {
        this.engine = engine;
        this.documents = documents;
        this.verifications = verifications;
        this.storage = storage;
        this.keys = keys;
        this.distributions = distributions;
    }

    // ---- import ---------------------------------------------------------------------------

    /**
     * @throws PdfEngine.Rejected the PDF is refused (nothing is stored)
     * @throws PdfEngine.Busy     the engine queue is full (nothing is stored)
     */
    public DocumentRecord importDocument(String ownerId, String filename, byte[] original) {
        String originalSha = sha256Hex(original);
        UUID embeddedId = UUID.randomUUID(); // v4, from SecureRandom (SEC-INT-01)
        PdfEngine.Protected protectedPdf = engine.protect(original, embeddedId);
        String protectedSha = sha256Hex(protectedPdf.pdf());

        String documentId = UUID.randomUUID().toString();
        IntegrityKeyRing.Seal seal = keys.seal(
                new IntegrityKeyRing.Association(documentId, embeddedId.toString(), originalSha, protectedSha));

        String originalKey = storage.store(original);
        String protectedKey = null;
        try {
            protectedKey = storage.store(protectedPdf.pdf());
            DocumentRecord doc = new DocumentRecord(documentId, ownerId, filename, originalSha, original.length,
                    originalKey, Instant.now().truncatedTo(ChronoUnit.MICROS),
                    new DocumentRecord.Protection(embeddedId.toString(), protectedSha, protectedKey,
                            techniques(protectedPdf.techniques()), seal.hmacHex(), seal.keyVersion()));
            documents.save(doc);
            return doc;
        } catch (RuntimeException e) {
            // no orphan file without metadata
            storage.delete(originalKey);
            if (protectedKey != null) storage.delete(protectedKey);
            throw e;
        }
    }

    // ---- verification -------------------------------------------------------------------

    /**
     * @param document         the authentic reference matched, if any
     * @param distribution     the authentic distributed copy whose exact hash was submitted, if any
     * @param referenceTampered a reference (document or distribution) matching the file FAILED
     *                          its HMAC check: the database was modified (SEC-AUD-04 alert)
     * @param techniques       techniques that yielded an identifier
     * @param conflictingIds   the techniques returned different identifiers
     */
    public record Outcome(VerificationRecord record, Optional<DocumentRecord> document,
                          Optional<DistributionRecord> distribution,
                          boolean referenceTampered, Set<Technique> techniques, boolean conflictingIds) {}

    /**
     * @throws PdfEngine.Rejected the submitted PDF is refused (dangerous or malformed)
     * @throws PdfEngine.Busy     the engine queue is full
     */
    public Outcome verify(String actorId, byte[] submitted) {
        String submittedSha = sha256Hex(submitted);
        PdfEngine.Extracted extracted = engine.extract(submitted);
        Set<UUID> ids = new LinkedHashSet<>(extracted.ids().values());

        VerificationStatus status;
        DocumentRecord match = null;
        DistributionRecord copy = null;
        boolean tampered = false;
        String extractedId = ids.isEmpty() ? null : ids.iterator().next().toString();

        if (ids.isEmpty()) {
            status = VerificationStatus.NOT_EXTRACTABLE;
        } else {
            List<DocumentRecord> authentic = new ArrayList<>();
            for (UUID id : ids) {
                Optional<DocumentRecord> candidate = documents.findByEmbeddedId(id.toString());
                if (candidate.isEmpty()) continue;
                if (sealIsValid(candidate.get())) authentic.add(candidate.get());
                else tampered = true;
            }
            if (authentic.isEmpty()) {
                status = VerificationStatus.UNKNOWN_ID;
            } else {
                match = authentic.getFirst();
                extractedId = match.protection().embeddedId();
                // Two techniques giving two different identifiers is itself a modification.
                boolean sameFile = ids.size() == 1 && submittedSha.equals(match.protection().protectedSha256());
                if (!sameFile && ids.size() == 1) {
                    // a distributed copy is a delivered version too (EF-14)
                    for (DistributionRecord d : distributions.findByDocumentAndCopySha(match.id(), submittedSha)) {
                        if (distributionSealIsValid(d)) {
                            copy = d;
                            break;
                        }
                        tampered = true;
                    }
                }
                status = sameFile || copy != null ? VerificationStatus.INTACT : VerificationStatus.MODIFIED;
            }
        }

        VerificationRecord record = new VerificationRecord(UUID.randomUUID().toString(),
                match == null ? null : match.id(), submittedSha, extractedId, status, actorId,
                Instant.now().truncatedTo(ChronoUnit.MICROS), copy == null ? null : copy.id());
        verifications.save(record);
        Set<Technique> found = extracted.ids().isEmpty()
                ? EnumSet.noneOf(Technique.class) : EnumSet.copyOf(extracted.ids().keySet());
        return new Outcome(record, Optional.ofNullable(match), Optional.ofNullable(copy), tampered, found, ids.size() > 1);
    }

    /** EF-T3: the distribution association (recipient, fingerprint, copy hash...) must carry a valid HMAC. */
    public boolean distributionSealIsValid(DistributionRecord d) {
        return keys.verify(new IntegrityKeyRing.DistributionAssociation(d.id(), d.documentId(), d.recipientId(),
                d.fingerprintId(), d.copySha256(), d.distributedAt().toString()), d.hmacKeyVersion(), d.associationHmac());
    }

    /** SEC-INT-02/03: the stored association must carry a valid HMAC. */
    public boolean sealIsValid(DocumentRecord d) {
        DocumentRecord.Protection p = d.protection();
        if (p == null) return false;
        return keys.verify(new IntegrityKeyRing.Association(d.id(), p.embeddedId(), d.originalSha256(),
                p.protectedSha256()), p.hmacKeyVersion(), p.associationHmac());
    }

    static String techniques(Collection<Technique> techniques) {
        return techniques.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
    }

    public static List<String> techniqueList(String stored) {
        return stored == null || stored.isEmpty() ? List.of() : Arrays.asList(stored.split(","));
    }

    public static String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
