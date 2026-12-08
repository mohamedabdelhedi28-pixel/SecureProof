package tn.supcom.secureproof.api.audit;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEntry;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.AuditQuery;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.iam.model.Roles;

/** Read-only access to the audit log for administrators (cahier des charges §2.1). */
@Path("/admin/audit")
@RequestScoped
@RolesAllowed(Roles.ADMIN)
@Produces(MediaType.APPLICATION_JSON)
public class AdminAuditResource {

    private static final int MAX_PAGE = 200;

    @Inject ChainedAuditService audit;
    @Inject RequestMetadata requestMetadata;

    /**
     * Newest entries first, optionally filtered (EF-19). {@code from}/{@code to} accept a UTC
     * date (whole day included) or an instant; {@code q} searches the detail, e.g. a document id.
     */
    @GET
    public JsonObject list(@QueryParam("limit") @DefaultValue("50") int limit,
                           @QueryParam("offset") @DefaultValue("0") int offset,
                           @QueryParam("type") String type,
                           @QueryParam("actor") String actor,
                           @QueryParam("outcome") String outcome,
                           @QueryParam("from") String from,
                           @QueryParam("to") String to,
                           @QueryParam("q") String text) {
        AuditQuery query = AuditFilters.parse(type, actor, outcome, from, to, text);
        int size = Math.clamp(limit, 1, MAX_PAGE);
        int skip = Math.max(0, offset);
        JsonArrayBuilder arr = Json.createArrayBuilder();
        for (AuditEntry e : audit.search(query, size, skip)) {
            arr.add(Json.createObjectBuilder()
                    .add("sequence", e.sequenceNumber())
                    .add("type", e.eventType().name())
                    .add("actor", e.actor())
                    .add("requestId", e.correlationId())
                    .add("sourceIp", e.sourceIp())
                    .add("timestamp", e.timestamp().toString())
                    .add("outcome", e.outcome())
                    .add("detail", e.detail())
                    .add("hmac", e.hmac()));
        }
        return Json.createObjectBuilder()
                .add("total", audit.count(query))
                .add("entries", arr)
                .build();
    }

    @GET
    @Path("/verify")
    public JsonObject verify() {
        boolean valid = audit.verifyChain();
        ChainedAuditService.ChainHead head = audit.head();
        audit.record(AuditEventType.AUDIT_CHAIN_VERIFIED, AuditContext.from(requestMetadata),
                valid ? "SUCCESS" : "FAILURE", "Manual chain verification up to #" + head.sequenceNumber());
        return Json.createObjectBuilder()
                .add("valid", valid)
                .add("headSequence", head.sequenceNumber())
                .add("headHmac", head.hmac())
                .build();
    }
}
