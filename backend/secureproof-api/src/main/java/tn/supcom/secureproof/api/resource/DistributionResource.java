package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.api.distribution.DistributionService;
import tn.supcom.secureproof.api.store.DistributionRecord;
import tn.supcom.secureproof.api.store.DistributionRepository;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.DocumentRepository;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.Inputs;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.iam.guard.OwnershipGuard;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.session.CurrentSession;

import java.time.Duration;
import java.util.Optional;

/**
 * Access to distributions by id.
 * <ul>
 *   <li>recipients list and download THEIR copies only (EF-15, MC-02): someone else's
 *       distribution answers 404, exactly like a missing one; a revoked one answers 410;</li>
 *   <li>the issuer of the document (or an administrator) revokes future access (EF-16),
 *       after a recent login (T-05, like the other sensitive administrative actions).</li>
 * </ul>
 */
@Path("/distributions")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class DistributionResource {

    static final Duration RECENT_AUTH = Duration.ofMinutes(10);

    @Inject DistributionRepository distributions;
    @Inject DocumentRepository documents;
    @Inject DistributionService service;
    @Inject ChainedAuditService audit;
    @Inject CurrentSession currentSession;
    @Inject RequestMetadata requestMetadata;

    /** The copies distributed to the current recipient, newest first. */
    @GET
    @RolesAllowed(Roles.DESTINATAIRE)
    public Response listOwn() {
        var arr = Json.createArrayBuilder();
        for (DistributionRecord d : distributions.findByRecipient(currentSession.userId())) {
            Optional<DocumentRecord> doc = documents.findById(d.documentId());
            var b = Json.createObjectBuilder()
                    .add("id", d.id())
                    .add("documentId", d.documentId())
                    .add("filename", doc.map(DocumentRecord::filename).orElse(""))
                    .add("distributedAt", d.distributedAt().toString())
                    .add("active", d.active());
            if (d.revokedAt() != null) b.add("revokedAt", d.revokedAt().toString());
            arr.add(b); // no fingerprint, no hash: the recipient does not need them
        }
        return Response.ok(arr.build()).build();
    }

    @GET
    @Path("/{id}/copy")
    @RolesAllowed(Roles.DESTINATAIRE)
    @Produces("application/pdf")
    public Response download(@PathParam("id") String rawId) {
        AuditContext ctx = AuditContext.from(requestMetadata);
        DistributionRecord d = distributions.findById(Inputs.requireUuid(rawId))
                .filter(x -> x.recipientId().equals(currentSession.userId()))
                .orElseThrow(() -> {
                    audit.record(AuditEventType.ACCESS_DENIED, ctx, "FAILURE",
                            "Download of distribution " + rawId.replaceAll("[^0-9a-fA-F-]", "?") + " refused: not the recipient or unknown");
                    return ProblemException.notFound();
                });
        DistributionService.Download result = service.download(d, currentSession.userId());
        return switch (result) {
            case DistributionService.Download.Copy c -> {
                audit.record(AuditEventType.DISTRIBUTION_DOWNLOAD, ctx, "SUCCESS",
                        "Downloaded copy of distribution " + d.id() + " (document " + d.documentId() + ")");
                String filename = documents.findById(d.documentId()).map(DocumentRecord::filename).orElse("document.pdf");
                yield Response.ok(c.pdf(), "application/pdf")
                        .header("Content-Disposition", DocumentResource.contentDisposition(filename))
                        .header("Cache-Control", "no-store")
                        .build();
            }
            case DistributionService.Download.Revoked r -> {
                audit.record(AuditEventType.DISTRIBUTION_DOWNLOAD, ctx, "FAILURE",
                        "Download of revoked distribution " + d.id() + " refused");
                throw ProblemException.gone("Access to this document has been revoked");
            }
            case DistributionService.Download.Tampered t -> {
                audit.record(AuditEventType.SECURITY_ALERT, ctx, "FAILURE",
                        "Distribution " + d.id() + ": " + t.what() + " — copy not served");
                throw ProblemException.conflict("This copy failed its integrity check and cannot be served");
            }
        };
    }

    @POST
    @Path("/{id}/revoke")
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    public Response revoke(@PathParam("id") String rawId) {
        DistributionRecord d = distributions.findById(Inputs.requireUuid(rawId)).orElseThrow(ProblemException::notFound);
        // the issuer of the document; if the document was deleted, whoever distributed it
        String owner = documents.findById(d.documentId()).map(DocumentRecord::ownerId).orElse(d.distributedBy());
        OwnershipGuard.requireOwnerOrAdmin(currentSession, owner);
        currentSession.requireRecentAuthentication(RECENT_AUTH);
        if (!service.revoke(d, currentSession.userId())) {
            throw ProblemException.conflict("This distribution is already revoked");
        }
        audit.record(AuditEventType.DISTRIBUTION_REVOKED, AuditContext.from(requestMetadata), "SUCCESS",
                "Revoked distribution " + d.id() + " of " + d.documentId() + " to " + d.recipientId());
        return Response.noContent().build();
    }
}
