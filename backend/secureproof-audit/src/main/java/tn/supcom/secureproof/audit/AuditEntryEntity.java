package tn.supcom.secureproof.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Table {@code audit_log}. Every column is {@code updatable = false}: Hibernate never
 * generates an UPDATE for this table (and the database refuses one anyway).
 */
@Entity
@Table(name = "audit_log")
public class AuditEntryEntity {

    @Id
    @Column(name = "sequence_number", nullable = false, updatable = false)
    private long sequenceNumber;

    @Column(name = "event_type", length = 40, nullable = false, updatable = false)
    private String eventType;

    @Column(name = "actor", length = ChainedAuditService.MAX_ACTOR, nullable = false, updatable = false)
    private String actor;

    @Column(name = "correlation_id", length = ChainedAuditService.MAX_REQUEST_ID, nullable = false, updatable = false)
    private String correlationId;

    @Column(name = "source_ip", length = ChainedAuditService.MAX_SOURCE_IP, nullable = false, updatable = false)
    private String sourceIp;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "outcome", length = ChainedAuditService.MAX_OUTCOME, nullable = false, updatable = false)
    private String outcome;

    @Column(name = "detail", length = ChainedAuditService.MAX_DETAIL, nullable = false, updatable = false)
    private String detail;

    @Column(name = "prev_hmac", length = 64, nullable = false, updatable = false)
    private String prevHmac;

    @Column(name = "hmac", length = 64, nullable = false, updatable = false)
    private String hmac;

    protected AuditEntryEntity() {
        // for JPA
    }

    static AuditEntryEntity from(AuditEntry e) {
        AuditEntryEntity x = new AuditEntryEntity();
        x.sequenceNumber = e.sequenceNumber();
        x.eventType = e.eventType().name();
        x.actor = e.actor();
        x.correlationId = e.correlationId();
        x.sourceIp = e.sourceIp();
        x.createdAt = e.timestamp();
        x.outcome = e.outcome();
        x.detail = e.detail();
        x.prevHmac = e.prevHmac();
        x.hmac = e.hmac();
        return x;
    }

    AuditEntry toModel() {
        return new AuditEntry(sequenceNumber, AuditEventType.valueOf(eventType), actor, correlationId,
                sourceIp, createdAt, outcome, detail, prevHmac, hmac);
    }
}
