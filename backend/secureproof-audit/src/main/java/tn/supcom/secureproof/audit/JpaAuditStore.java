package tn.supcom.secureproof.audit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    @Override
    public List<AuditEntry> search(AuditQuery query, int limit, int offset) {
        Map<String, Object> params = new LinkedHashMap<>();
        var q = em.createQuery("SELECT a FROM AuditEntryEntity a" + where(query, params)
                + " ORDER BY a.sequenceNumber DESC", AuditEntryEntity.class);
        params.forEach(q::setParameter);
        return q.setFirstResult(offset).setMaxResults(limit)
                .getResultStream().map(AuditEntryEntity::toModel).toList();
    }

    @Override
    public long count(AuditQuery query) {
        Map<String, Object> params = new LinkedHashMap<>();
        var q = em.createQuery("SELECT COUNT(a) FROM AuditEntryEntity a" + where(query, params), Long.class);
        params.forEach(q::setParameter);
        return q.getSingleResult();
    }

    /** Only constant fragments are concatenated; every value is a bound parameter (SEC-WEB-05). */
    private static String where(AuditQuery query, Map<String, Object> params) {
        List<String> clauses = new ArrayList<>();
        if (query.type() != null) {
            clauses.add("a.eventType = :type");
            params.put("type", query.type().name());
        }
        if (query.actor() != null) {
            clauses.add("a.actor = :actor");
            params.put("actor", query.actor());
        }
        if (query.outcome() != null) {
            clauses.add("a.outcome = :outcome");
            params.put("outcome", query.outcome());
        }
        if (query.from() != null) {
            clauses.add("a.createdAt >= :fromTime");
            params.put("fromTime", query.from());
        }
        if (query.to() != null) {
            clauses.add("a.createdAt < :toTime");
            params.put("toTime", query.to());
        }
        if (query.text() != null) {
            clauses.add("a.detail LIKE :text ESCAPE '!'");
            params.put("text", "%" + query.text().replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%");
        }
        return clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
    }
}
