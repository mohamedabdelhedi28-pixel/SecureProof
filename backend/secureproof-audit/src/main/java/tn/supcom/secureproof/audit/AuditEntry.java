package tn.supcom.secureproof.audit;

import java.time.Instant;

/**
 * One immutable entry in the audit chain.
 * prevHmac links this entry to the one before it; hmac covers all entry fields
 * plus prevHmac, so any insertion, deletion, or modification breaks the chain.
 */
public record AuditEntry(
        long sequenceNumber,
        AuditEventType eventType,
        String actor,
        String correlationId,
        String sourceIp,
        Instant timestamp,
        String outcome,
        String detail,
        String prevHmac,
        String hmac
) {}
