package tn.supcom.secureproof.api.store;

import java.time.Instant;

/**
 * One verification (cahier des charges §3.4, table "document_verifications"). Append-only.
 *
 * @param documentId the matched document, null when none matched
 * @param extractedId the hidden identifier found in the file, null when none
 * @param distributionId the distributed copy whose exact hash was submitted, null otherwise
 */
public record VerificationRecord(
        String id,
        String documentId,
        String submittedSha256,
        String extractedId,
        VerificationStatus status,
        String performedBy,
        Instant verifiedAt,
        String distributionId
) {

    public VerificationRecord(String id, String documentId, String submittedSha256, String extractedId,
                              VerificationStatus status, String performedBy, Instant verifiedAt) {
        this(id, documentId, submittedSha256, extractedId, status, performedBy, verifiedAt, null);
    }
}
