package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObjectBuilder;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.api.analysis.AnalysisService;
import tn.supcom.secureproof.api.filter.RateLimits;
import tn.supcom.secureproof.api.store.AnalysisRecord;
import tn.supcom.secureproof.api.store.AnalysisRepository;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.Inputs;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.engine.PdfMagicBytesValidator;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.session.CurrentSession;

import java.io.InputStream;

/**
 * Investigation of suspect PDFs. Analysts and administrators only (SEC-AUTHZ-05): the results
 * link fingerprints to recipients. The submitted file is untrusted and goes through the same
 * checks as an import (SEC-DOC-05).
 */
@Path("/analyses")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({Roles.ANALYSTE, Roles.ADMIN})
public class AnalysisResource {

    @Inject AnalysisService service;
    @Inject AnalysisRepository analyses;
    @Inject RateLimits rateLimits;
    @Inject ChainedAuditService audit;
    @Inject CurrentSession currentSession;
    @Inject RequestMetadata requestMetadata;

    @POST
    @Consumes({"application/pdf", MediaType.APPLICATION_OCTET_STREAM})
    public Response analyse(@QueryParam("documentId") String documentId,
                            @HeaderParam("Content-Length") Long contentLength, InputStream body) {
        AuditContext ctx = AuditContext.from(requestMetadata);
        String restrict = documentId == null ? null : Inputs.requireUuid(documentId);

        long retryAfter = rateLimits.acquireAnalysis(currentSession.userId());
        if (retryAfter > 0) {
            audit.record(AuditEventType.RATE_LIMITED, ctx, "FAILURE", "Analysis rate limit reached");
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
            audit.record(AuditEventType.ANALYSIS_PERFORMED, ctx, "FAILURE", "Rejected non-PDF analysis");
            throw ProblemException.unsupportedMediaType("The file is not a PDF document");
        }

        AnalysisService.Outcome outcome;
        try {
            outcome = service.analyse(currentSession.userId(), content, restrict);
        } catch (RuntimeException e) {
            throw EngineErrors.handle(e, audit, AuditEventType.ANALYSIS_PERFORMED, ctx, "Analysis");
        }
        AnalysisRecord a = outcome.record();
        AnalysisService.Findings f = outcome.findings();
        if (f.referenceTampered()) {
            audit.record(AuditEventType.SECURITY_ALERT, ctx, "FAILURE",
                    "Analysis " + a.id() + ": a reference failed its HMAC check: possible database tampering");
        }
        audit.record(AuditEventType.ANALYSIS_PERFORMED, ctx, "SUCCESS",
                "Analysis " + a.id() + ": " + a.integrityStatus() + " / " + a.confidence()
                        + (a.distributionId() != null ? " (distribution " + a.distributionId() + ")" : "")
                        + " submitted sha256=" + a.submittedSha256() + " report sha256=" + a.reportSha256());

        var suspects = Json.createArrayBuilder();
        for (AnalysisService.Suspect s : f.suspects()) {
            suspects.add(Json.createObjectBuilder()
                    .add("distributionId", s.distribution().id())
                    .add("documentId", s.distribution().documentId())
                    .add("recipientId", s.distribution().recipientId())
                    .add("recipientEmail", s.recipientEmail())
                    .add("fingerprintId", s.distribution().fingerprintId())
                    .add("watermarkDetected", s.evidence().watermark())
                    .add("watermarkScore", s.z())
                    .add("fingerprintDetected", s.evidence().fingerprint())
                    .add("fingerprintBits", s.agreement())
                    .add("exactCopy", s.evidence().exactCopy())
                    .add("referenceIntegrity", s.evidence().sealValid()));
        }
        var reasons = Json.createArrayBuilder();
        f.attribution().reasons().forEach(reasons::add);
        var techniques = Json.createArrayBuilder();
        f.techniques().forEach(techniques::add);
        return Response.status(Response.Status.CREATED).entity(toDto(a, true)
                .add("techniquesFound", techniques)
                .add("candidatesExamined", f.candidatesExamined())
                .add("truncated", f.truncated())
                .add("reasons", reasons)
                .add("suspects", suspects)
                .build()).build();
    }

    @GET
    public Response list() {
        var arr = Json.createArrayBuilder();
        analyses.findRecent().forEach(a -> arr.add(toDto(a, service.sealIsValid(a))));
        return Response.ok(arr.build()).build();
    }

    @GET
    @Path("/{id}")
    public Response get(@PathParam("id") String id) {
        AnalysisRecord a = load(id);
        return Response.ok(toDto(a, service.sealIsValid(a)).build()).build();
    }

    @GET
    @Path("/{id}/report")
    @Produces("application/pdf")
    public Response report(@PathParam("id") String id) {
        AnalysisRecord a = load(id);
        AuditContext ctx = AuditContext.from(requestMetadata);
        byte[] pdf = service.report(a).orElseThrow(() -> {
            audit.record(AuditEventType.SECURITY_ALERT, ctx, "FAILURE",
                    "Report of analysis " + a.id() + " failed its integrity check: not served");
            return ProblemException.conflict("This report failed its integrity check and cannot be served");
        });
        audit.record(AuditEventType.ANALYSIS_REPORT_DOWNLOAD, ctx, "SUCCESS",
                "Report of analysis " + a.id() + " (sha256=" + a.reportSha256() + ")");
        return Response.ok(pdf, "application/pdf")
                .header("Content-Disposition", DocumentResource.contentDisposition("rapport-investigation-" + a.id() + ".pdf"))
                .header("Cache-Control", "no-store")
                .build();
    }

    private AnalysisRecord load(String id) {
        return analyses.findById(Inputs.requireUuid(id)).orElseThrow(ProblemException::notFound);
    }

    private static JsonObjectBuilder toDto(AnalysisRecord a, boolean intact) {
        var b = Json.createObjectBuilder()
                .add("id", a.id())
                .add("analyzedAt", a.analyzedAt().toString())
                .add("performedBy", a.performedBy())
                .add("submittedSha256", a.submittedSha256())
                .add("integrityStatus", a.integrityStatus())
                .add("confidence", a.confidence())
                .add("reportSha256", a.reportSha256())
                .add("recordIntegrity", intact);
        if (a.documentId() != null) b.add("documentId", a.documentId());
        if (a.distributionId() != null) b.add("distributionId", a.distributionId());
        return b;
    }
}
