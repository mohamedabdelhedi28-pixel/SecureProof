package tn.supcom.secureproof.api.store;

import java.time.Instant;

/**
 * One investigation of a suspect PDF (table "analyses"). Append-only: it is evidence.
 *
 * @param confidence      CONFIRMED, PROBABLE or INCONCLUSIVE (EF-17)
 * @param distributionId  the designated distribution when exactly one is, else null
 * @param reportSha256    SHA-256 of the exported report (SEC-NR-02)
 * @param associationHmac HMAC binding id / file / result / report (T-04)
 */
public record AnalysisRecord(
        String id,
        String performedBy,
        Instant analyzedAt,
        String submittedSha256,
        String verificationId,
        String integrityStatus,
        String confidence,
        String documentId,
        String distributionId,
        String reportSha256,
        String reportStorageKey,
        String associationHmac,
        int hmacKeyVersion
) {}
