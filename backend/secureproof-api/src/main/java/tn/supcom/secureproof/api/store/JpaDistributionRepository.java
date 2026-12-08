package tn.supcom.secureproof.api.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class JpaDistributionRepository implements DistributionRepository {

    /** Bound on the lists returned at once. */
    static final int MAX_RESULTS = 500;

    @PersistenceContext
    EntityManager em;

    public JpaDistributionRepository() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaDistributionRepository(EntityManager em) {
        this.em = em;
    }

    @Override
    @Transactional
    public void saveAll(List<DistributionRecord> distributions) {
        distributions.forEach(d -> em.persist(DistributionEntity.from(d)));
        em.flush();
    }

    @Override
    public Optional<DistributionRecord> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(em.find(DistributionEntity.class, id)).map(DistributionEntity::toModel);
    }

    @Override
    public List<DistributionRecord> findByDocument(String documentId) {
        return list("SELECT d FROM DistributionEntity d WHERE d.documentId = :v ORDER BY d.distributedAt DESC, d.id", documentId);
    }

    @Override
    public List<DistributionRecord> findRecent(int limit) {
        return em.createQuery("SELECT d FROM DistributionEntity d ORDER BY d.distributedAt DESC, d.id", DistributionEntity.class)
                .setMaxResults(limit)
                .getResultStream()
                .map(DistributionEntity::toModel)
                .toList();
    }

    @Override
    public List<DistributionRecord> findByRecipient(String recipientId) {
        return list("SELECT d FROM DistributionEntity d WHERE d.recipientId = :v ORDER BY d.distributedAt DESC, d.id", recipientId);
    }

    @Override
    public List<DistributionRecord> findByDocumentAndCopySha(String documentId, String copySha256) {
        return em.createQuery("SELECT d FROM DistributionEntity d WHERE d.documentId = :doc AND d.copySha256 = :sha "
                        + "ORDER BY d.distributedAt DESC, d.id", DistributionEntity.class)
                .setParameter("doc", documentId)
                .setParameter("sha", copySha256)
                .setMaxResults(MAX_RESULTS)
                .getResultStream()
                .map(DistributionEntity::toModel)
                .toList();
    }

    @Override
    public List<String> activeRecipients(String documentId) {
        return em.createQuery("SELECT d.recipientId FROM DistributionEntity d "
                        + "WHERE d.documentId = :doc AND d.revokedAt IS NULL", String.class)
                .setParameter("doc", documentId)
                .getResultList();
    }

    @Override
    @Transactional
    public boolean revoke(String id, String revokedBy, Instant at) {
        DistributionEntity e = em.find(DistributionEntity.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (e == null || !e.revoke(revokedBy, at)) return false;
        em.flush();
        return true;
    }

    @Override
    @Transactional
    public void recordDownload(String id, String distributionId, String downloadedBy, Instant at) {
        em.persist(new DownloadEntity(id, distributionId, downloadedBy, at));
        em.flush();
    }

    @Override
    public Map<String, Long> downloadCounts(String documentId) {
        Map<String, Long> out = new HashMap<>();
        em.createQuery("SELECT w.distributionId, COUNT(w) FROM DownloadEntity w, DistributionEntity d "
                        + "WHERE w.distributionId = d.id AND d.documentId = :doc GROUP BY w.distributionId", Object[].class)
                .setParameter("doc", documentId)
                .getResultList()
                .forEach(r -> out.put((String) r[0], (Long) r[1]));
        return out;
    }

    private List<DistributionRecord> list(String jpql, String value) {
        return em.createQuery(jpql, DistributionEntity.class)
                .setParameter("v", value)
                .setMaxResults(MAX_RESULTS)
                .getResultStream()
                .map(DistributionEntity::toModel)
                .toList();
    }
}
