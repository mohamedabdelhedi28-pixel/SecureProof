package tn.supcom.secureproof.api.store;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Distributions (EF-11 .. EF-16). Insert, read and revoke only: no update of the other
 * columns, no delete.
 */
public interface DistributionRepository {

    /** All or nothing: one transaction for the whole batch. */
    void saveAll(List<DistributionRecord> distributions);

    Optional<DistributionRecord> findById(String id);

    /** Newest first. */
    List<DistributionRecord> findByDocument(String documentId);

    /** The most recent distributions of all documents, at most {@code limit} (investigation). */
    List<DistributionRecord> findRecent(int limit);

    /** Newest first. */
    List<DistributionRecord> findByRecipient(String recipientId);

    /** Copies of the document whose exact hash is this one (verification of a copy). */
    List<DistributionRecord> findByDocumentAndCopySha(String documentId, String copySha256);

    /** Recipients that already hold an active copy of the document. */
    List<String> activeRecipients(String documentId);

    /** @return false when unknown or already revoked */
    boolean revoke(String id, String revokedBy, Instant at);

    void recordDownload(String id, String distributionId, String downloadedBy, Instant at);

    /** Number of downloads per distribution of the document (EF-15). */
    Map<String, Long> downloadCounts(String documentId);
}
