package tn.supcom.secureproof.api.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class JpaDocumentRepository implements DocumentRepository {

    @PersistenceContext
    EntityManager em;

    public JpaDocumentRepository() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaDocumentRepository(EntityManager em) {
        this.em = em;
    }

    @Override
    @Transactional
    public void save(DocumentRecord doc) {
        em.persist(DocumentEntity.from(doc));
        em.flush();
    }

    @Override
    public Optional<DocumentRecord> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(em.find(DocumentEntity.class, id)).map(DocumentEntity::toModel);
    }

    @Override
    public Optional<DocumentRecord> findByEmbeddedId(String embeddedId) {
        if (embeddedId == null) return Optional.empty();
        return em.createQuery("SELECT d FROM DocumentEntity d WHERE d.embeddedId = :eid", DocumentEntity.class)
                .setParameter("eid", embeddedId)
                .getResultStream()
                .findFirst()
                .map(DocumentEntity::toModel);
    }

    @Override
    public List<DocumentRecord> findByOwner(String ownerId) {
        return em.createQuery("SELECT d FROM DocumentEntity d WHERE d.ownerId = :owner "
                        + "ORDER BY d.uploadedAt DESC, d.id", DocumentEntity.class)
                .setParameter("owner", ownerId)
                .getResultStream()
                .map(DocumentEntity::toModel)
                .toList();
    }

    @Override
    @Transactional
    public boolean delete(String id) {
        DocumentEntity e = em.find(DocumentEntity.class, id);
        if (e == null) return false;
        em.remove(e);
        return true;
    }
}
