package tn.supcom.secureproof.api.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.util.List;

@ApplicationScoped
public class JpaVerificationRepository implements VerificationRepository {

    /** Bound on the history returned at once. */
    static final int MAX_RESULTS = 200;

    @PersistenceContext
    EntityManager em;

    public JpaVerificationRepository() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaVerificationRepository(EntityManager em) {
        this.em = em;
    }

    @Override
    @Transactional
    public void save(VerificationRecord verification) {
        em.persist(VerificationEntity.from(verification));
        em.flush();
    }

    @Override
    public List<VerificationRecord> findByDocument(String documentId) {
        return em.createQuery("SELECT v FROM VerificationEntity v WHERE v.documentId = :doc "
                        + "ORDER BY v.verifiedAt DESC, v.id", VerificationEntity.class)
                .setParameter("doc", documentId)
                .setMaxResults(MAX_RESULTS)
                .getResultStream()
                .map(VerificationEntity::toModel)
                .toList();
    }
}
