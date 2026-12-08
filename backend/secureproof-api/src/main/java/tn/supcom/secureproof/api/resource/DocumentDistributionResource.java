package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.api.distribution.DistributionService;
import tn.supcom.secureproof.api.filter.RateLimits;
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
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.session.CurrentSession;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Distribution of one document (EF-11 .. EF-14, EF-18 history). Distributing: owner or
 * administrator; reading the history: also analysts. A foreign document answers 404.
 * The fingerprint/recipient link is shown to analysts and administrators only (SEC-AUTHZ-05).
 */
@Path("/documents/{documentId}/distributions")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class DocumentDistributionResource {

    @Inject DocumentRepository documents;
    @Inject DistributionRepository distributions;
    @Inject DistributionService service;
    @Inject UserRepository users;
    @Inject RateLimits rateLimits;
    @Inject ChainedAuditService audit;
    @Inject CurrentSession currentSession;
    @Inject RequestMetadata requestMetadata;
    @Inject Validator validator;

    public record DistributeRequest(
            @NotNull @Size(min = 1, max = DistributionService.MAX_RECIPIENTS)
            List<@NotNull @Pattern(regexp = "[0-9a-fA-F-]{36}") String> recipientIds) {}

    @POST
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    @Consumes(MediaType.APPLICATION_JSON)
    public Response distribute(@PathParam("documentId") String documentId, DistributeRequest request) {
        AuditContext ctx = AuditContext.from(requestMetadata);
        DocumentRecord doc = loadAuthorized(documentId);
        Inputs.requireValid(validator, request);
        List<String> recipientIds = request.recipientIds().stream().map(Inputs::requireUuid).toList();

        long retryAfter = rateLimits.acquireDistribution(currentSession.userId());
        if (retryAfter > 0) {
            audit.record(AuditEventType.RATE_LIMITED, ctx, "FAILURE", "Distribution rate limit reached");
            throw ProblemException.tooManyRequests(retryAfter);
        }

        List<DistributionRecord> created;
        try {
            created = service.distribute(doc, currentSession.userId(), recipientIds);
        } catch (DistributionService.Refused e) {
            throw refused(e, doc, ctx);
        } catch (RuntimeException e) {
            throw EngineErrors.handle(e, audit, AuditEventType.DISTRIBUTION_CREATED, ctx, "Distribution of " + doc.id());
        }
        for (DistributionRecord d : created) {
            audit.record(AuditEventType.DISTRIBUTION_CREATED, ctx, "SUCCESS",
                    "Distribution " + d.id() + " of " + doc.id() + " to " + d.recipientId()
                            + " (fingerprint " + d.fingerprintId() + ", copy sha256=" + d.copySha256()
                            + ", key v" + d.hmacKeyVersion() + ")");
        }
        var arr = Json.createArrayBuilder();
        Map<String, String> emails = emails(created);
        created.forEach(d -> arr.add(toDto(d, emails, 0L, true, seesFingerprints())));
        return Response.status(Response.Status.CREATED).entity(arr.build()).build();
    }

    /** History of the document's distributions, newest first (EF-18), with download counts (EF-15). */
    @GET
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN, Roles.ANALYSTE})
    public Response list(@PathParam("documentId") String documentId) {
        DocumentRecord doc = currentSession.hasRole(UserRole.ANALYSTE)
                ? documents.findById(Inputs.requireUuid(documentId)).orElseThrow(ProblemException::notFound)
                : loadAuthorized(documentId);
        List<DistributionRecord> all = distributions.findByDocument(doc.id());
        Map<String, Long> downloads = distributions.downloadCounts(doc.id());
        Map<String, String> emails = emails(all);
        var arr = Json.createArrayBuilder();
        for (DistributionRecord d : all) {
            boolean intact = service.sealIsValid(d);
            if (!intact) {
                audit.record(AuditEventType.SECURITY_ALERT, AuditContext.from(requestMetadata), "FAILURE",
                        "Distribution " + d.id() + " failed its HMAC check: possible database tampering");
            }
            arr.add(toDto(d, emails, downloads.getOrDefault(d.id(), 0L), intact, seesFingerprints()));
        }
        return Response.ok(arr.build()).build();
    }

    private ProblemException refused(DistributionService.Refused e, DocumentRecord doc, AuditContext ctx) {
        audit.record(e.reason() == DistributionService.Refused.Reason.REFERENCE_TAMPERED
                        ? AuditEventType.SECURITY_ALERT : AuditEventType.DISTRIBUTION_CREATED,
                ctx, "FAILURE", "Distribution of " + doc.id() + " refused: " + e.reason());
        return switch (e.reason()) {
            case INVALID_RECIPIENTS -> ProblemException.badRequest(e.getMessage());
            case ALREADY_DISTRIBUTED, NOT_PROTECTED, REFERENCE_TAMPERED -> ProblemException.conflict(e.getMessage());
        };
    }

    private DocumentRecord loadAuthorized(String rawId) {
        String id = Inputs.requireUuid(rawId);
        DocumentRecord doc = documents.findById(id).orElseThrow(ProblemException::notFound);
        OwnershipGuard.requireOwnerOrAdmin(currentSession, doc.ownerId());
        return doc;
    }

    private Map<String, String> emails(List<DistributionRecord> list) {
        return list.stream().map(DistributionRecord::recipientId).distinct()
                .flatMap(id -> users.findById(id).stream())
                .collect(Collectors.toMap(UserAccount::id, UserAccount::email));
    }

    private boolean seesFingerprints() {
        return currentSession.hasRole(UserRole.ADMIN) || currentSession.hasRole(UserRole.ANALYSTE);
    }

    static JsonObject toDto(DistributionRecord d, Map<String, String> emails, long downloads, boolean intact,
                            boolean withFingerprint) {
        var b = Json.createObjectBuilder()
                .add("id", d.id())
                .add("documentId", d.documentId())
                .add("recipientId", d.recipientId())
                .add("recipientEmail", emails.getOrDefault(d.recipientId(), ""))
                .add("copySha256", d.copySha256())
                .add("distributedAt", d.distributedAt().toString())
                .add("active", d.active())
                .add("downloads", downloads)
                .add("referenceIntegrity", intact);
        if (withFingerprint) b.add("fingerprintId", d.fingerprintId());
        if (d.revokedAt() != null) b.add("revokedAt", d.revokedAt().toString());
        return b.build();
    }
}
