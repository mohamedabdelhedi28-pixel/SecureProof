package tn.supcom.secureproof.api.store;

import java.util.List;
import java.util.Optional;

/**
 * Document metadata. Production: {@link JpaDocumentRepository} (MySQL, table documents).
 * File bytes live in PdfStorage, never in the database.
 */
public interface DocumentRepository {

    void save(DocumentRecord doc);

    Optional<DocumentRecord> findById(String id);

    /** Newest first. */
    List<DocumentRecord> findByOwner(String ownerId);

    boolean delete(String id);
}
