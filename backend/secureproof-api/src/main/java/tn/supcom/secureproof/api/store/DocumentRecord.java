package tn.supcom.secureproof.api.store;

import java.time.Instant;

/**
 * Metadata of an imported document (cahier des charges §3.4, table "documents").
 *
 * @param storageKey random key of the original file in PdfStorage — never a user value
 * @param originalSha256 SHA-256 of the file exactly as imported (EF-04)
 * @param protection the protected version (EF-05..07); null only for documents imported
 *                   before the PDF engine existed (they cannot be verified)
 */
public record DocumentRecord(
        String id,
        String ownerId,
        String filename,
        String originalSha256,
        long sizeBytes,
        String storageKey,
        Instant uploadedAt,
        Protection protection
) {

    /**
     * @param embeddedId UUID v4 hidden in the protected PDF (SEC-INT-01)
     * @param protectedSha256 SHA-256 of the protected file as delivered
     * @param protectedStorageKey random key of the protected file in PdfStorage
     * @param techniques techniques carrying the identifier, e.g. "PDFSTEG,OPAC"
     * @param associationHmac HMAC-SHA-256 (hex) of the association (SEC-INT-02)
     * @param hmacKeyVersion version of the integrity key that produced associationHmac
     */
    public record Protection(
            String embeddedId,
            String protectedSha256,
            String protectedStorageKey,
            String techniques,
            String associationHmac,
            int hmacKeyVersion
    ) {}
}
