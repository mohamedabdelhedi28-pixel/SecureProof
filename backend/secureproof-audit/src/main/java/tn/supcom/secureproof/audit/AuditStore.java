package tn.supcom.secureproof.audit;

import java.util.List;
import java.util.Optional;

/**
 * Append-only storage of the audit chain. Production: {@link JpaAuditStore} (MySQL, table
 * {@code audit_log}, INSERT/SELECT only). There is deliberately no update or delete method.
 */
public interface AuditStore {

    /** Persists and commits the entry before returning, independently of any caller transaction. */
    void append(AuditEntry entry);

    /** Entry with the highest sequence number. */
    Optional<AuditEntry> last();

    /** Oldest first, starting at {@code fromSequence} (inclusive). */
    List<AuditEntry> range(long fromSequence, int limit);

    /** Newest first. */
    List<AuditEntry> latest(int limit, int offset);

    long count();

    /** Matching entries, newest first (EF-19). */
    List<AuditEntry> search(AuditQuery query, int limit, int offset);

    long count(AuditQuery query);
}
