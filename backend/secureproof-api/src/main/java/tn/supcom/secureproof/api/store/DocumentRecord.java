package tn.supcom.secureproof.api.store;

import java.time.Instant;

/**
 * Metadata of an imported document (cahier des charges §3.4, table "documents").
 *
 * @param storageKey random key of the original file in PdfStorage — never a user value
 * @param originalSha256 SHA-256 of the file exactly as imported (EF-04)
 *
 * Phase 3 adds embedded_id (hidden UUID) and protected_hash (EF-07).
 */
public record DocumentRecord(
        String id,
        String ownerId,
        String filename,
        String originalSha256,
        long sizeBytes,
        String storageKey,
        Instant uploadedAt
) {}
