package tn.supcom.secureproof.audit;

/**
 * Who did it, from where, in which request (cahier conceptuel §4.4.6, SEC-NR-01).
 */
public record AuditContext(String actor, String requestId, String sourceIp) {

    public static final String SYSTEM = "system";

    public AuditContext {
        actor = actor == null ? "anonymous" : actor;
        requestId = requestId == null ? "-" : requestId;
        sourceIp = sourceIp == null ? "-" : sourceIp;
    }

    public static AuditContext system() {
        return new AuditContext(SYSTEM, "-", "-");
    }

    /** Context of the current HTTP request (actor id, request id, client IP). */
    public static AuditContext from(tn.supcom.secureproof.common.web.RequestMetadata meta) {
        return meta == null ? system() : new AuditContext(meta.actorId(), meta.requestId(), meta.clientIp());
    }

    /** Same request, but a different actor (e.g. right after a successful login). */
    public AuditContext withActor(String newActor) {
        return new AuditContext(newActor, requestId, sourceIp);
    }
}
