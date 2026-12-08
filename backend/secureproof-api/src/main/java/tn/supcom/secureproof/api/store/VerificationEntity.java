package tn.supcom.secureproof.api.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Table {@code document_verifications}: insert-only (grants + triggers in mysql-security.sql). */
@Entity
@Table(name = "document_verifications")
public class VerificationEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "document_id", length = 36, updatable = false)
    private String documentId;

    @Column(name = "submitted_sha256", length = 64, nullable = false, updatable = false)
    private String submittedSha256;

    @Column(name = "extracted_id", length = 36, updatable = false)
    private String extractedId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 16, nullable = false, updatable = false)
    private VerificationStatus status;

    @Column(name = "performed_by", length = 36, nullable = false, updatable = false)
    private String performedBy;

    @Column(name = "verified_at", nullable = false, updatable = false)
    private Instant verifiedAt;

    @Column(name = "distribution_id", length = 36, updatable = false)
    private String distributionId;

    protected VerificationEntity() {
        // for JPA
    }

    static VerificationEntity from(VerificationRecord v) {
        VerificationEntity e = new VerificationEntity();
        e.id = v.id();
        e.documentId = v.documentId();
        e.submittedSha256 = v.submittedSha256();
        e.extractedId = v.extractedId();
        e.status = v.status();
        e.performedBy = v.performedBy();
        e.verifiedAt = v.verifiedAt();
        e.distributionId = v.distributionId();
        return e;
    }

    VerificationRecord toModel() {
        return new VerificationRecord(id, documentId, submittedSha256, extractedId, status, performedBy, verifiedAt,
                distributionId);
    }
}
