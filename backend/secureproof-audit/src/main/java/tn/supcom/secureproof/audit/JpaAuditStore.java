package tn.supcom.secureproof.audit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.util.List;
import java.util.Optional;

@ApplicationScoped
public class JpaAuditStore implements AuditStore {

    @PersistenceContext
    EntityManager em;

    public JpaAuditStore() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaAuditStore(EntityManager em) {
        this.em = em;
    }

    /**
     * Own transaction (REQUIRES_NEW): an audit entry is committed even if the caller's
     * transaction later rolls back — e.g. a refused operation must still leave a trace.
     */
    @Override
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    public void append(AuditEntry entry) {
        em.persist(AuditEntryEntity.from(entry));
        em.flush();
    }

    @Override
    public Optional<AuditEntry> last() {
        return em.createQuery("SELECT a FROM AuditEntryEntity a ORDER BY a.sequenceNumber DESC",
                        AuditEntryEntity.class)
                .setMaxResults(1)
                .getResultStream()
                .findFirst()
                .map(AuditEntryEntity::toModel);
    }

    @Override
    public List<AuditEntry> range(long fromSequence, int limit) {
        return em.createQuery("SELECT a FROM AuditEntryEntity a WHERE a.sequenceNumber >= :from "
                        + "ORDER BY a.sequenceNumber ASC", AuditEntryEntity.class)
                .setParameter("from", fromSequence)
                .setMaxResults(limit)
                .getResultStream()
                .map(AuditEntryEntity::toModel)
                .toList();
    }

    @Override
    public List<AuditEntry> latest(int limit, int offset) {
        return em.createQuery("SELECT a FROM AuditEntryEntity a ORDER BY a.sequenceNumber DESC",
                        AuditEntryEntity.class)
                .setFirstResult(offset)
                .setMaxResults(limit)
                .getResultStream()
                .map(AuditEntryEntity::toModel)
                .toList();
    }

    @Override
    public long count() {
        return em.createQuery("SELECT COUNT(a) FROM AuditEntryEntity a", Long.class).getSingleResult();
    }
}
