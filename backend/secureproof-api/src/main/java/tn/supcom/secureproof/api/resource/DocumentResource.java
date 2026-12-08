package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import tn.supcom.secureproof.api.distribution.DistributionService;
import tn.supcom.secureproof.api.filter.RateLimits;
import tn.supcom.secureproof.api.storage.Filenames;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.storage.StorageIntegrityException;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.DocumentRepository;
import tn.supcom.secureproof.api.store.VerificationRepository;
import tn.supcom.secureproof.api.integrity.DocumentProtectionService;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.Inputs;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.engine.PdfMagicBytesValidator;
import tn.supcom.secureproof.iam.guard.OwnershipGuard;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.session.CurrentSession;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Document import, protection and metadata (cahier des charges §2.2.2, EF-01..07).
 * Verification of a submitted file: {@link VerificationResource}.
 *
 * Every endpoint checks the role (annotation) and, for a given id, the ownership
 * (OwnershipGuard — a foreign document answers 404 exactly like a missing one).
 */
@Path("/documents")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class DocumentResource {

    static final long MAX_BYTES = PdfMagicBytesValidator.MAX_PDF_SIZE_BYTES;

    @Inject DocumentRepository store;
    @Inject VerificationRepository verifications;
    @Inject DocumentProtectionService protection;
    @Inject DistributionService distributionService;
    @Inject PdfStorage storage;
    @Inject RateLimits rateLimits;
    @Inject ChainedAuditService audit;
    @Inject CurrentSession currentSession;
    @Inject RequestMetadata requestMetadata;

    @POST
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    @Consumes({"application/pdf", MediaType.APPLICATION_OCTET_STREAM})
    public Response upload(@QueryParam("filename") String rawFilename,
                           @HeaderParam("Content-Length") Long contentLength,
                           InputStream body) {
        String actor = currentSession.userId();
        String filename = Filenames.sanitize(rawFilename);
        AuditContext ctx = AuditContext.from(requestMetadata);

        long retryAfter = rateLimits.acquireImport(actor);
        if (retryAfter > 0) {
            audit.record(AuditEventType.RATE_LIMITED, ctx, "FAILURE", "Import rate limit reached");
            throw ProblemException.tooManyRequests(retryAfter);
        }
        if (contentLength != null && contentLength > MAX_BYTES) {
            throw ProblemException.payloadTooLarge("The file exceeds the 20 MiB limit");
        }

        byte[] content = readAtMost(body, MAX_BYTES);
        if (content.length == 0) {
            throw ProblemException.badRequest("The request body is empty");
        }
        if (!PdfMagicBytesValidator.isValidHeaderAndSize(content, content.length)) {
            audit.record(AuditEventType.DOCUMENT_UPLOAD, ctx, "FAILURE", "Rejected non-PDF upload: " + filename);
            throw ProblemException.unsupportedMediaType("The file is not a PDF document");
        }

        DocumentRecord doc;
        try {
            doc = protection.importDocument(actor, filename, content);
        } catch (RuntimeException e) {
            throw EngineErrors.handle(e, audit, AuditEventType.DOCUMENT_UPLOAD, ctx, "Import of " + filename);
        }
        DocumentRecord.Protection p = doc.protection();
        audit.record(AuditEventType.DOCUMENT_UPLOAD, ctx, "SUCCESS",
                "Imported and protected " + doc.id() + " (" + filename + ", " + content.length
                        + " bytes, sha256=" + doc.originalSha256() + ", protected sha256=" + p.protectedSha256()
                        + ", techniques=" + p.techniques() + ", key v" + p.hmacKeyVersion() + ")");

        return Response.created(UriBuilder.fromPath("/documents/{id}").build(doc.id()))
                .entity(toDto(doc))
                .build();
    }

    @GET
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    public Response listOwn() {
        var arr = Json.createArrayBuilder();
        store.findByOwner(currentSession.userId()).forEach(d -> arr.add(toDto(d)));
        return Response.ok(arr.build()).build();
    }

    @GET
    @Path("/{id}")
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    public Response getById(@PathParam("id") String id) {
        return Response.ok(toDto(loadAuthorized(id))).build();
    }

    /**
     * The protected version, the only one meant to be distributed (EF-07). The original is
     * kept server-side as evidence and is never served.
     */
    @GET
    @Path("/{id}/protected")
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    @Produces("application/pdf")
    public Response downloadProtected(@PathParam("id") String id) {
        DocumentRecord doc = loadAuthorized(id);
        if (doc.protection() == null) {
            throw ProblemException.conflict("This document was imported before protection existed");
        }
        byte[] pdf;
        try {
            pdf = storage.read(doc.protection().protectedStorageKey());
        } catch (StorageIntegrityException e) {
            audit.record(AuditEventType.SECURITY_ALERT, AuditContext.from(requestMetadata), "FAILURE",
                    "Protected file of " + doc.id() + " failed authentication: not served");
            throw ProblemException.conflict("This file failed its integrity check and cannot be served");
        }
        audit.record(AuditEventType.DOCUMENT_DOWNLOAD, AuditContext.from(requestMetadata), "SUCCESS",
                "Downloaded protected version of " + doc.id());
        return Response.ok(pdf, "application/pdf")
                .header("Content-Disposition", contentDisposition(doc.filename()))
                .header("Cache-Control", "no-store")
                .build();
    }

    /** Verification history of one document (EF-10), newest first. */
    @GET
    @Path("/{id}/verifications")
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN, Roles.ANALYSTE})
    public Response verificationHistory(@PathParam("id") String id) {
        DocumentRecord doc = currentSession.hasRole(UserRole.ANALYSTE)
                ? store.findById(Inputs.requireUuid(id)).orElseThrow(ProblemException::notFound)
                : loadAuthorized(id);
        var arr = Json.createArrayBuilder();
        verifications.findByDocument(doc.id()).forEach(v -> arr.add(Json.createObjectBuilder()
                .add("id", v.id())
                .add("status", v.status().name())
                .add("submittedSha256", v.submittedSha256())
                .add("performedBy", v.performedBy())
                .add("verifiedAt", v.verifiedAt().toString())
                .add("distributionId", v.distributionId() == null ? "" : v.distributionId())));
        return Response.ok(arr.build()).build();
    }

    @DELETE
    @Path("/{id}")
    @RolesAllowed(Roles.ADMIN)
    public Response delete(@PathParam("id") String id) {
        DocumentRecord doc = loadAuthorized(id);
        // distributions stay on record (evidence for investigations); access to them ends here
        int revoked = distributionService.retireAll(doc.id(), currentSession.userId());
        store.delete(doc.id());
        storage.delete(doc.storageKey());
        if (doc.protection() != null) storage.delete(doc.protection().protectedStorageKey());
        audit.record(AuditEventType.DOCUMENT_DELETE, AuditContext.from(requestMetadata), "SUCCESS",
                "Deleted " + doc.id() + " (" + doc.filename() + ", sha256=" + doc.originalSha256()
                        + "); " + revoked + " active distribution(s) revoked, copies deleted");
        return Response.noContent().build();
    }

    private DocumentRecord loadAuthorized(String rawId) {
        String id = Inputs.requireUuid(rawId);
        DocumentRecord doc = store.findById(id).orElseThrow(ProblemException::notFound);
        OwnershipGuard.requireOwnerOrAdmin(currentSession, doc.ownerId());
        return doc;
    }

    /** Reads the body but never more than {@code max} bytes (memory exhaustion, D-01). */
    static byte[] readAtMost(InputStream in, long max) {
        if (in == null) return new byte[0];
        try (in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > max) {
                    throw ProblemException.payloadTooLarge("The file exceeds the 20 MiB limit");
                }
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw ProblemException.badRequest("The upload could not be read");
        }
    }

    static String sha256Hex(byte[] content) {
        return DocumentProtectionService.sha256Hex(content);
    }

    /**
     * RFC 6266 / RFC 5987: an ASCII fallback plus the exact UTF-8 name. The name was already
     * sanitized at import (no quotes, no control characters), so no header injection.
     */
    static String contentDisposition(String filename) {
        StringBuilder ascii = new StringBuilder();
        filename.codePoints().forEach(c -> ascii.append(c >= 0x20 && c < 0x7f && c != '"' && c != '\\' ? (char) c : '_'));
        String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }

    static JsonObject toDto(DocumentRecord doc) {
        var b = Json.createObjectBuilder()
                .add("id", doc.id())
                .add("filename", doc.filename())
                .add("sha256", doc.originalSha256())
                .add("sizeBytes", doc.sizeBytes())
                .add("uploadedAt", doc.uploadedAt().toString())
                .add("protected", doc.protection() != null);
        if (doc.protection() != null) {
            var techniques = Json.createArrayBuilder();
            DocumentProtectionService.techniqueList(doc.protection().techniques()).forEach(techniques::add);
            b.add("protectedSha256", doc.protection().protectedSha256()).add("techniques", techniques);
        }
        return b.build();
    }
}
