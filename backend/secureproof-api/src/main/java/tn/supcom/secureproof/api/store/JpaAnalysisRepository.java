package tn.supcom.secureproof.api.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class JpaAnalysisRepository implements AnalysisRepository {

    static final int MAX_RESULTS = 200;

    @PersistenceContext
    EntityManager em;

    public JpaAnalysisRepository() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaAnalysisRepository(EntityManager em) {
        this.em = em;
    }

    @Override
    @Transactional
    public void save(AnalysisRecord analysis) {
        em.persist(AnalysisEntity.from(analysis));
        em.flush();
    }

    @Override
    public Optional<AnalysisRecord> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(em.find(AnalysisEntity.class, id)).map(AnalysisEntity::toModel);
    }

    @Override
    public List<AnalysisRecord> findRecent() {
        return em.createQuery("SELECT a FROM AnalysisEntity a ORDER BY a.analyzedAt DESC, a.id", AnalysisEntity.class)
                .setMaxResults(MAX_RESULTS)
                .getResultStream()
                .map(AnalysisEntity::toModel)
                .toList();
    }
}
