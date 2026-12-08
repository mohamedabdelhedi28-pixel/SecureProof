package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.api.filter.RateLimits;
import tn.supcom.secureproof.api.integrity.DocumentProtectionService;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.VerificationRecord;
import tn.supcom.secureproof.api.store.VerificationStatus;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.engine.PdfMagicBytesValidator;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.session.CurrentSession;

import java.io.InputStream;

/**
 * Verification of a submitted PDF (EF-08..10, SEC-INT-04, SEC-DOC-05).
 *
 * The submitted file goes through exactly the same checks as an import (size, signature,
 * then the isolated engine, which refuses dangerous PDFs). Every verification is stored
 * (append-only) and audited; a reference failing its HMAC check raises a SECURITY_ALERT
 * (SEC-AUD-04).
 *
 * Disclosure: the matched document (id, name, date) is returned only to its owner, an
 * administrator or an analyst. Another issuer only learns the status.
 */
@Path("/verifications")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class VerificationResource {

    @Inject DocumentProtectionService protection;
    @Inject RateLimits rateLimits;
    @Inject ChainedAuditService audit;
    @Inject CurrentSession currentSession;
    @Inject RequestMetadata requestMetadata;

    @POST
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN, Roles.ANALYSTE})
    @Consumes({"application/pdf", MediaType.APPLICATION_OCTET_STREAM})
    public Response verify(@HeaderParam("Content-Length") Long contentLength, InputStream body) {
        String actor = currentSession.userId();
        AuditContext ctx = AuditContext.from(requestMetadata);

        long retryAfter = rateLimits.acquireVerification(actor);
        if (retryAfter > 0) {
            audit.record(AuditEventType.RATE_LIMITED, ctx, "FAILURE", "Verification rate limit reached");
            throw ProblemException.tooManyRequests(retryAfter);
        }
        if (contentLength != null && contentLength > DocumentResource.MAX_BYTES) {
            throw ProblemException.payloadTooLarge("The file exceeds the 20 MiB limit");
        }
        byte[] content = DocumentResource.readAtMost(body, DocumentResource.MAX_BYTES);
        if (content.length == 0) {
            throw ProblemException.badRequest("The request body is empty");
        }
        if (!PdfMagicBytesValidator.isValidHeaderAndSize(content, content.length)) {
            audit.record(AuditEventType.DOCUMENT_VERIFY_FAILURE, ctx, "FAILURE", "Rejected non-PDF verification");
            throw ProblemException.unsupportedMediaType("The file is not a PDF document");
        }

        DocumentProtectionService.Outcome outcome;
        try {
            outcome = protection.verify(actor, content);
        } catch (RuntimeException e) {
            throw EngineErrors.handle(e, audit, AuditEventType.DOCUMENT_VERIFY_FAILURE, ctx, "Verification");
        }
        VerificationRecord v = outcome.record();

        if (outcome.referenceTampered()) {
            audit.record(AuditEventType.SECURITY_ALERT, ctx, "FAILURE",
                    "Integrity reference failed its HMAC check for hidden id " + v.extractedId()
                            + " (verification " + v.id() + "): possible database tampering");
        }
        audit.record(v.status() == VerificationStatus.INTACT
                        ? AuditEventType.DOCUMENT_VERIFY_SUCCESS : AuditEventType.DOCUMENT_VERIFY_FAILURE,
                ctx, "SUCCESS", "Verification " + v.id() + ": " + v.status()
                        + (v.documentId() != null ? " for document " + v.documentId() : "")
                        + (v.distributionId() != null ? " (distributed copy " + v.distributionId() + ")" : "")
                        + " (submitted sha256=" + v.submittedSha256() + ")");

        var techniques = Json.createArrayBuilder();
        outcome.techniques().forEach(t -> techniques.add(t.name()));
        var result = Json.createObjectBuilder()
                .add("id", v.id())
                .add("status", v.status().name())
                .add("submittedSha256", v.submittedSha256())
                .add("verifiedAt", v.verifiedAt().toString())
                .add("techniquesFound", techniques)
                .add("referenceIntegrity", !outcome.referenceTampered());
        outcome.document().filter(this::mayDisclose).ifPresent(d -> {
            result.add("document", Json.createObjectBuilder()
                    .add("id", d.id())
                    .add("filename", d.filename())
                    .add("uploadedAt", d.uploadedAt().toString()));
            // exact copy of a distribution: who received it is part of the answer (EF-14)
            outcome.distribution().ifPresent(c -> result.add("distribution", Json.createObjectBuilder()
                    .add("id", c.id())
                    .add("recipientId", c.recipientId())
                    .add("distributedAt", c.distributedAt().toString())
                    .add("active", c.active())));
        });
        return Response.ok(result.build()).build();
    }

    private boolean mayDisclose(DocumentRecord d) {
        return d.ownerId().equals(currentSession.userId())
                || currentSession.hasRole(UserRole.ADMIN) || currentSession.hasRole(UserRole.ANALYSTE);
    }
}
