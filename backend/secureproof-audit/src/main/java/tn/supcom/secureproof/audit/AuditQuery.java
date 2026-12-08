package tn.supcom.secureproof.audit;

import java.time.Instant;

/**
 * Filters of an audit consultation (EF-19); a null field does not filter.
 *
 * @param from included
 * @param to   excluded
 * @param text fragment of the detail field, e.g. the identifier of a resource
 */
public record AuditQuery(AuditEventType type, String actor, String outcome,
                         Instant from, Instant to, String text) {

    public static AuditQuery all() {
        return new AuditQuery(null, null, null, null, null, null);
    }

    public static AuditQuery since(AuditEventType type, Instant from) {
        return new AuditQuery(type, null, null, from, null, null);
    }
}
