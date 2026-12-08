package tn.supcom.secureproof.api.distribution;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tn.supcom.secureproof.api.engine.MarkingKeys;
import tn.supcom.secureproof.api.engine.PdfEngine;
import tn.supcom.secureproof.api.integrity.DocumentProtectionService;
import tn.supcom.secureproof.api.integrity.IntegrityKeyRing;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.storage.StorageIntegrityException;
import tn.supcom.secureproof.api.store.DistributionRecord;
import tn.supcom.secureproof.api.store.DistributionRepository;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Individualised distribution (cahier conceptuel §4.5.2, EF-11 .. EF-16, EF-T3).
 *
 * For each recipient: a distribution id and 64 random fingerprint bits; marking seeds derived
 * from the integrity key (never stored); the isolated engine writes the DCT watermark and the
 * QIM fingerprint into a copy of the protected version and checks them; WildFly computes the
 * SHA-256 of the final copy (EF-14), seals distribution / document / recipient / fingerprint /
 * hash / date with HMAC (EF-T3) and stores the copy under a random key.
 *
 * Whole batch or nothing: if one copy fails, no distribution is recorded and the copies
 * already stored are deleted.
 */
@ApplicationScoped
public class DistributionService {

    /** Each recipient costs one worker run (≈ 1 s): bounded per request (SEC-RES-02). */
    public static final int MAX_RECIPIENTS = 10;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final System.Logger LOG = System.getLogger(DistributionService.class.getName());

    @Inject PdfEngine engine;
    @Inject DistributionRepository distributions;
    @Inject UserRepository users;
    @Inject PdfStorage storage;
    @Inject IntegrityKeyRing keys;
    @Inject DocumentProtectionService protection;

    public DistributionService() {
        // for CDI
    }

    /** For tests. */
    public DistributionService(PdfEngine engine, DistributionRepository distributions, UserRepository users,
                               PdfStorage storage, IntegrityKeyRing keys, DocumentProtectionService protection) {
        this.engine = engine;
        this.distributions = distributions;
        this.users = users;
        this.storage = storage;
        this.keys = keys;
        this.protection = protection;
    }

    /** A business refusal, mapped to an HTTP problem by the resource. */
    public static final class Refused extends RuntimeException {
        public enum Reason { INVALID_RECIPIENTS, ALREADY_DISTRIBUTED, NOT_PROTECTED, REFERENCE_TAMPERED }

        private final Reason reason;

        Refused(Reason reason, String message) {
            super(message, null, false, false);
            this.reason = reason;
        }

        public Reason reason() {
            return reason;
        }
    }

    // ---- creation (EF-11 .. EF-14) ------------------------------------------------------------

    /**
     * @param recipientIds distinct ids of enabled DESTINATAIRE accounts, 1 to {@value #MAX_RECIPIENTS}
     * @throws Refused            invalid recipients, recipient already holding an active copy,
     *                            unprotected document, or tampered reference
     * @throws PdfEngine.Rejected / Busy / Failure from the engine (nothing is recorded)
     */
    public List<DistributionRecord> distribute(DocumentRecord doc, String actorId, List<String> recipientIds) {
        Set<String> recipients = validateRecipients(recipientIds);
        Set<String> already = new HashSet<>(distributions.activeRecipients(doc.id()));
        if (recipients.stream().anyMatch(already::contains)) {
            throw new Refused(Refused.Reason.ALREADY_DISTRIBUTED, "A recipient already holds an active copy");
        }
        byte[] protectedPdf = authenticProtectedVersion(doc);

        List<DistributionRecord> created = new ArrayList<>();
        Set<String> fingerprints = new HashSet<>();
        try {
            for (String recipient : recipients) {
                String id = UUID.randomUUID().toString();
                long fingerprint;
                do {
                    fingerprint = RANDOM.nextLong();
                } while (!fingerprints.add(MarkingKeys.hex(fingerprint))); // 2^-64 per pair, but be exact

                int keyVersion = keys.currentVersion();
                PdfEngine.Marked marked = engine.mark(protectedPdf, keys.markingKeys(keyVersion, id, fingerprint));
                String sha = DocumentProtectionService.sha256Hex(marked.pdf());
                Instant at = Instant.now().truncatedTo(ChronoUnit.MICROS);
                IntegrityKeyRing.Seal seal = keys.seal(new IntegrityKeyRing.DistributionAssociation(
                        id, doc.id(), recipient, MarkingKeys.hex(fingerprint), sha, at.toString()));
                String storageKey = storage.store(marked.pdf());
                created.add(new DistributionRecord(id, doc.id(), recipient, actorId, MarkingKeys.hex(fingerprint),
                        sha, storageKey, at, null, null, seal.hmacHex(), seal.keyVersion()));
            }
            distributions.saveAll(created);
            return created;
        } catch (RuntimeException e) {
            created.forEach(d -> storage.delete(d.copyStorageKey())); // no orphan copy
            throw e;
        }
    }

    private Set<String> validateRecipients(List<String> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > MAX_RECIPIENTS) {
            throw new Refused(Refused.Reason.INVALID_RECIPIENTS, "Select between 1 and " + MAX_RECIPIENTS + " recipients");
        }
        Set<String> out = new LinkedHashSet<>();
        for (String id : ids) {
            UserAccount u = id == null ? null : users.findById(id).orElse(null);
            // one message for every case: unknown id, disabled account, wrong role, duplicate
            if (u == null || !u.enabled() || u.role() != UserRole.DESTINATAIRE || !out.add(u.id())) {
                throw new Refused(Refused.Reason.INVALID_RECIPIENTS, "Recipients must be distinct, enabled DESTINATAIRE accounts");
            }
        }
        return out;
    }

    /**
     * The protected version, only if its stored reference passes the HMAC check and the stored
     * file still has the sealed hash: never individualise a file that was swapped on disk.
     */
    private byte[] authenticProtectedVersion(DocumentRecord doc) {
        if (doc.protection() == null) {
            throw new Refused(Refused.Reason.NOT_PROTECTED, "This document was imported before protection existed");
        }
        if (!protection.sealIsValid(doc)) {
            throw new Refused(Refused.Reason.REFERENCE_TAMPERED, "The document reference failed its integrity check");
        }
        byte[] pdf;
        try {
            pdf = storage.read(doc.protection().protectedStorageKey());
        } catch (StorageIntegrityException e) {
            throw new Refused(Refused.Reason.REFERENCE_TAMPERED, "The stored protected file failed authentication");
        }
        if (!DocumentProtectionService.sha256Hex(pdf).equals(doc.protection().protectedSha256())) {
            throw new Refused(Refused.Reason.REFERENCE_TAMPERED, "The stored protected file does not match its reference");
        }
        return pdf;
    }

    // ---- integrity of a distribution (EF-T3) --------------------------------------------------

    public boolean sealIsValid(DistributionRecord d) {
        return protection.distributionSealIsValid(d);
    }

    // ---- download (EF-15) ------------------------------------------------------------------

    public sealed interface Download {
        record Copy(DistributionRecord distribution, byte[] pdf) implements Download {}

        record Revoked(DistributionRecord distribution) implements Download {}

        /** The reference or the stored file failed its integrity check: never served. */
        record Tampered(DistributionRecord distribution, String what) implements Download {}
    }

    /** Caller has already checked that {@code d} belongs to the current recipient. */
    public Download download(DistributionRecord d, String actorId) {
        if (!d.active()) return new Download.Revoked(d);
        if (!sealIsValid(d)) return new Download.Tampered(d, "distribution reference failed its HMAC check");
        byte[] pdf;
        try {
            pdf = storage.read(d.copyStorageKey());
        } catch (StorageIntegrityException e) {
            return new Download.Tampered(d, "stored copy failed authentication");
        }
        if (!DocumentProtectionService.sha256Hex(pdf).equals(d.copySha256())) {
            return new Download.Tampered(d, "stored copy does not match its SHA-256");
        }
        distributions.recordDownload(UUID.randomUUID().toString(), d.id(), actorId,
                Instant.now().truncatedTo(ChronoUnit.MICROS));
        return new Download.Copy(d, pdf);
    }

    // ---- revocation (EF-16) -----------------------------------------------------------------

    /**
     * Stops future downloads. Copies already downloaded are not affected (cahier des charges
     * §2.2.7) and the distribution stays on record for investigations.
     *
     * @return false if it was already revoked
     */
    public boolean revoke(DistributionRecord d, String actorId) {
        return distributions.revoke(d.id(), actorId, Instant.now().truncatedTo(ChronoUnit.MICROS));
    }

    /** When a document is deleted: revoke its active distributions and delete the copies. */
    public int retireAll(String documentId, String actorId) {
        int revoked = 0;
        for (DistributionRecord d : distributions.findByDocument(documentId)) {
            if (d.active() && revoke(d, actorId)) revoked++;
            try {
                storage.delete(d.copyStorageKey());
            } catch (IllegalArgumentException e) {
                // a malformed key (row edited in the DB) must not block the deletion of the document
                LOG.log(System.Logger.Level.WARNING, "Distribution {0} has an invalid storage key", d.id());
            }
        }
        return revoked;
    }
}
