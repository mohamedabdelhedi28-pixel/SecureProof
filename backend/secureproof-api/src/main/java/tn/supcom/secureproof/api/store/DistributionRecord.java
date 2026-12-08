package tn.supcom.secureproof.api.store;

import java.time.Instant;

/**
 * One marked copy delivered to one recipient (table "distributions", EF-11 .. EF-16).
 * Never deleted; only the revocation may be set, once.
 *
 * @param fingerprintId   64 random bits (16 hex) written in the copy by QIM (EF-13)
 * @param copySha256      SHA-256 of the copy as delivered
 * @param copyStorageKey  random key of the copy in PdfStorage
 * @param revokedAt       null while the distribution is active
 * @param associationHmac HMAC of the distribution association (EF-T3)
 * @param hmacKeyVersion  integrity key version (also derives the marking seeds)
 */
public record DistributionRecord(
        String id,
        String documentId,
        String recipientId,
        String distributedBy,
        String fingerprintId,
        String copySha256,
        String copyStorageKey,
        Instant distributedAt,
        Instant revokedAt,
        String revokedBy,
        String associationHmac,
        int hmacKeyVersion
) {

    public boolean active() {
        return revokedAt == null;
    }
}
