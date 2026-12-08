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
import tn.supcom.secureproof.api.filter.RateLimits;
import tn.supcom.secureproof.api.storage.Filenames;
import tn.supcom.secureproof.api.storage.PdfStorage;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.DocumentRepository;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.Inputs;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.engine.PdfMagicBytesValidator;
import tn.supcom.secureproof.iam.guard.OwnershipGuard;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.session.CurrentSession;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Document import and metadata (cahier des charges §2.2.2).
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

        String sha256 = sha256Hex(content);
        String storageKey = storage.store(content);
        DocumentRecord doc = new DocumentRecord(UUID.randomUUID().toString(), actor, filename, sha256,
                content.length, storageKey, Instant.now().truncatedTo(ChronoUnit.MICROS));
        store.save(doc);
        audit.record(AuditEventType.DOCUMENT_UPLOAD, ctx, "SUCCESS",
                "Imported " + doc.id() + " (" + filename + ", " + content.length + " bytes, sha256=" + sha256 + ")");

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
     * Integrity reference recorded at import. The full verification of a submitted file
     * (extract hidden UUID, check HMAC, compare SHA-256) comes with the PDF engine (phase 3).
     */
    @GET
    @Path("/{id}/verify")
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    public Response verify(@PathParam("id") String id) {
        DocumentRecord doc = loadAuthorized(id);
        audit.record(AuditEventType.DOCUMENT_VERIFY_SUCCESS, AuditContext.from(requestMetadata), "SUCCESS",
                "Integrity reference read for " + doc.id());
        JsonObject result = Json.createObjectBuilder(toDto(doc))
                .add("integrityStatus", "REGISTERED")
                .build();
        return Response.ok(result).build();
    }

    @DELETE
    @Path("/{id}")
    @RolesAllowed(Roles.ADMIN)
    public Response delete(@PathParam("id") String id) {
        DocumentRecord doc = loadAuthorized(id);
        store.delete(doc.id());
        storage.delete(doc.storageKey());
        audit.record(AuditEventType.DOCUMENT_DELETE, AuditContext.from(requestMetadata), "SUCCESS",
                "Deleted " + doc.id() + " (" + doc.filename() + ", sha256=" + doc.originalSha256() + ")");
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
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static JsonObject toDto(DocumentRecord doc) {
        return Json.createObjectBuilder()
                .add("id", doc.id())
                .add("filename", doc.filename())
                .add("sha256", doc.originalSha256())
                .add("sizeBytes", doc.sizeBytes())
                .add("uploadedAt", doc.uploadedAt().toString())
                .build();
    }
}
