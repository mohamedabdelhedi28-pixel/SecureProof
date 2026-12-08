package tn.supcom.secureproof.api.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Table {@code distributions}. Every column is {@code updatable = false} except the two of the
 * revocation, matching the MySQL column grant and trigger (mysql-security.sql).
 */
@Entity
@Table(name = "distributions")
public class DistributionEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "document_id", length = 36, nullable = false, updatable = false)
    private String documentId;

    @Column(name = "recipient_id", length = 36, nullable = false, updatable = false)
    private String recipientId;

    @Column(name = "distributed_by", length = 36, nullable = false, updatable = false)
    private String distributedBy;

    @Column(name = "fingerprint_id", length = 16, nullable = false, updatable = false, unique = true)
    private String fingerprintId;

    @Column(name = "copy_sha256", length = 64, nullable = false, updatable = false)
    private String copySha256;

    @Column(name = "copy_storage_key", length = 36, nullable = false, updatable = false, unique = true)
    private String copyStorageKey;

    @Column(name = "distributed_at", nullable = false, updatable = false)
    private Instant distributedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revoked_by", length = 36)
    private String revokedBy;

    @Column(name = "association_hmac", length = 64, nullable = false, updatable = false)
    private String associationHmac;

    @Column(name = "hmac_key_version", nullable = false, updatable = false)
    private int hmacKeyVersion;

    protected DistributionEntity() {
        // for JPA
    }

    static DistributionEntity from(DistributionRecord d) {
        DistributionEntity e = new DistributionEntity();
        e.id = d.id();
        e.documentId = d.documentId();
        e.recipientId = d.recipientId();
        e.distributedBy = d.distributedBy();
        e.fingerprintId = d.fingerprintId();
        e.copySha256 = d.copySha256();
        e.copyStorageKey = d.copyStorageKey();
        e.distributedAt = d.distributedAt();
        e.revokedAt = d.revokedAt();
        e.revokedBy = d.revokedBy();
        e.associationHmac = d.associationHmac();
        e.hmacKeyVersion = d.hmacKeyVersion();
        return e;
    }

    boolean revoke(String by, Instant at) {
        if (revokedAt != null) return false;
        revokedAt = at;
        revokedBy = by;
        return true;
    }

    DistributionRecord toModel() {
        return new DistributionRecord(id, documentId, recipientId, distributedBy, fingerprintId, copySha256,
                copyStorageKey, distributedAt, revokedAt, revokedBy, associationHmac, hmacKeyVersion);
    }
}
