package tn.supcom.secureproof.api.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Table {@code analyses}: insert-only (grants + triggers in mysql-security.sql). */
@Entity
@Table(name = "analyses")
public class AnalysisEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;
    @Column(name = "performed_by", length = 36, nullable = false, updatable = false)
    private String performedBy;
    @Column(name = "analyzed_at", nullable = false, updatable = false)
    private Instant analyzedAt;
    @Column(name = "submitted_sha256", length = 64, nullable = false, updatable = false)
    private String submittedSha256;
    @Column(name = "verification_id", length = 36, nullable = false, updatable = false)
    private String verificationId;
    @Column(name = "integrity_status", length = 16, nullable = false, updatable = false)
    private String integrityStatus;
    @Column(name = "confidence", length = 16, nullable = false, updatable = false)
    private String confidence;
    @Column(name = "document_id", length = 36, updatable = false)
    private String documentId;
    @Column(name = "distribution_id", length = 36, updatable = false)
    private String distributionId;
    @Column(name = "report_sha256", length = 64, nullable = false, updatable = false)
    private String reportSha256;
    @Column(name = "report_storage_key", length = 36, nullable = false, updatable = false, unique = true)
    private String reportStorageKey;
    @Column(name = "association_hmac", length = 64, nullable = false, updatable = false)
    private String associationHmac;
    @Column(name = "hmac_key_version", nullable = false, updatable = false)
    private int hmacKeyVersion;

    protected AnalysisEntity() {
        // for JPA
    }

    static AnalysisEntity from(AnalysisRecord a) {
        AnalysisEntity e = new AnalysisEntity();
        e.id = a.id();
        e.performedBy = a.performedBy();
        e.analyzedAt = a.analyzedAt();
        e.submittedSha256 = a.submittedSha256();
        e.verificationId = a.verificationId();
        e.integrityStatus = a.integrityStatus();
        e.confidence = a.confidence();
        e.documentId = a.documentId();
        e.distributionId = a.distributionId();
        e.reportSha256 = a.reportSha256();
        e.reportStorageKey = a.reportStorageKey();
        e.associationHmac = a.associationHmac();
        e.hmacKeyVersion = a.hmacKeyVersion();
        return e;
    }

    AnalysisRecord toModel() {
        return new AnalysisRecord(id, performedBy, analyzedAt, submittedSha256, verificationId, integrityStatus,
                confidence, documentId, distributionId, reportSha256, reportStorageKey, associationHmac, hmacKeyVersion);
    }
}
