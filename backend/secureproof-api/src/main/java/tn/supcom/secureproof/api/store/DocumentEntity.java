package tn.supcom.secureproof.api.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Table {@code documents} (schema.sql + 002_document_protection.sql). The owner is a plain
 * id column (FK in the schema), not a JPA relation. Rows are never updated by the application.
 */
@Entity
@Table(name = "documents")
public class DocumentEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "owner_id", length = 36, nullable = false, updatable = false)
    private String ownerId;

    @Column(name = "filename", length = 255, nullable = false)
    private String filename;

    @Column(name = "original_sha256", length = 64, nullable = false, updatable = false)
    private String originalSha256;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "storage_key", length = 36, nullable = false, unique = true, updatable = false)
    private String storageKey;

    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private Instant uploadedAt;

    @Column(name = "embedded_id", length = 36, unique = true, updatable = false)
    private String embeddedId;

    @Column(name = "protected_sha256", length = 64, updatable = false)
    private String protectedSha256;

    @Column(name = "protected_storage_key", length = 36, unique = true, updatable = false)
    private String protectedStorageKey;

    @Column(name = "techniques", length = 32, updatable = false)
    private String techniques;

    @Column(name = "association_hmac", length = 64, updatable = false)
    private String associationHmac;

    @Column(name = "hmac_key_version", updatable = false)
    private Integer hmacKeyVersion;

    protected DocumentEntity() {
        // for JPA
    }

    static DocumentEntity from(DocumentRecord d) {
        DocumentEntity e = new DocumentEntity();
        e.id = d.id();
        e.ownerId = d.ownerId();
        e.filename = d.filename();
        e.originalSha256 = d.originalSha256();
        e.sizeBytes = d.sizeBytes();
        e.storageKey = d.storageKey();
        e.uploadedAt = d.uploadedAt();
        DocumentRecord.Protection p = d.protection();
        if (p != null) {
            e.embeddedId = p.embeddedId();
            e.protectedSha256 = p.protectedSha256();
            e.protectedStorageKey = p.protectedStorageKey();
            e.techniques = p.techniques();
            e.associationHmac = p.associationHmac();
            e.hmacKeyVersion = p.hmacKeyVersion();
        }
        return e;
    }

    DocumentRecord toModel() {
        // A partially filled protection (manual DB edit) is treated as no protection at all.
        DocumentRecord.Protection p = embeddedId == null || protectedSha256 == null || protectedStorageKey == null
                || techniques == null || associationHmac == null || hmacKeyVersion == null
                ? null
                : new DocumentRecord.Protection(embeddedId, protectedSha256, protectedStorageKey,
                        techniques, associationHmac, hmacKeyVersion);
        return new DocumentRecord(id, ownerId, filename, originalSha256, sizeBytes, storageKey, uploadedAt, p);
    }
}
