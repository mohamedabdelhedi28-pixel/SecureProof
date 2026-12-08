package tn.supcom.secureproof.api.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Table {@code documents}. The owner is a plain id column (FK in the schema), not a JPA relation. */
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
        return e;
    }

    DocumentRecord toModel() {
        return new DocumentRecord(id, ownerId, filename, originalSha256, sizeBytes, storageKey, uploadedAt);
    }
}
