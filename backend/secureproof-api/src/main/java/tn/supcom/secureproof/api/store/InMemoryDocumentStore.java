package tn.supcom.secureproof.api.store;

import jakarta.enterprise.context.ApplicationScoped;

import java.util.Collection;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory document metadata store.
 * TODO (phase 2): replace with JPA + MySQL (same public methods). File bytes live in PdfStorage.
 */
@ApplicationScoped
public class InMemoryDocumentStore {

    private final ConcurrentHashMap<String, DocumentRecord> store = new ConcurrentHashMap<>();

    public void save(DocumentRecord doc) {
        store.put(doc.id(), doc);
    }

    public Optional<DocumentRecord> findById(String id) {
        return Optional.ofNullable(store.get(id));
    }

    public Collection<DocumentRecord> findByOwner(String ownerId) {
        return store.values().stream()
                .filter(d -> d.ownerId().equals(ownerId))
                .sorted(Comparator.comparing(DocumentRecord::uploadedAt).reversed())
                .toList();
    }

    public boolean delete(String id) {
        return store.remove(id) != null;
    }
}
