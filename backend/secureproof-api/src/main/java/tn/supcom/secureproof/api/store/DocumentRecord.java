package tn.supcom.secureproof.api.store;

import java.time.Instant;

public record DocumentRecord(
        String id,
        String ownerId,
        String filename,
        String sha256Hex,
        long sizeBytes,
        Instant uploadedAt
) {}
