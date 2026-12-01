package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.*;
import tn.supcom.secureproof.api.store.DocumentRecord;
import tn.supcom.secureproof.api.store.InMemoryDocumentStore;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.engine.PdfMagicBytesValidator;
import tn.supcom.secureproof.iam.guard.OwnershipGuard;

import java.security.MessageDigest;
import java.time.Instant;
import java.util.Collection;
import java.util.HexFormat;
import java.util.UUID;

@Path("/documents")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class DocumentResource {

    @Inject InMemoryDocumentStore store;
    @Inject ChainedAuditService auditService;
    @Context SecurityContext securityContext;

    @POST
    @RolesAllowed({"SUBMITTER", "ADMIN"})
    @Consumes(MediaType.APPLICATION_OCTET_STREAM)
    public Response upload(
            @QueryParam("filename") @DefaultValue("document.pdf") String filename,
            byte[] content) {

        String actor = actorId();
        String corrId = UUID.randomUUID().toString();

        if (!PdfMagicBytesValidator.isValidHeaderAndSize(content, content.length)) {
            auditService.record(AuditEventType.DOCUMENT_UPLOAD, actor, corrId, "FAILURE",
                    "Invalid PDF rejected: " + filename);
            throw new BadRequestException("Not a valid PDF or file exceeds the 20 MiB limit");
        }

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String sha256 = HexFormat.of().formatHex(digest.digest(content));
            String docId = UUID.randomUUID().toString();
            DocumentRecord doc = new DocumentRecord(docId, actor, filename, sha256, content.length, Instant.now());
            store.save(doc);
            auditService.record(AuditEventType.DOCUMENT_UPLOAD, actor, corrId, "SUCCESS",
                    "Uploaded " + filename + " (" + content.length + " bytes)");
            return Response.status(Response.Status.CREATED).entity(toDto(doc)).build();
        } catch (Exception e) {
            auditService.record(AuditEventType.DOCUMENT_UPLOAD, actor, corrId, "FAILURE",
                    "Upload processing failed: " + filename);
            throw new InternalServerErrorException("Upload failed");
        }
    }

    @GET
    @Path("/{id}")
    @RolesAllowed({"SUBMITTER", "VERIFIER", "ADMIN"})
    public Response getById(@PathParam("id") String id) {
        DocumentRecord doc = store.findById(id).orElseThrow(() -> new NotFoundException("Document not found"));
        OwnershipGuard.requireOwner(securityContext, doc.ownerId());
        return Response.ok(toDto(doc)).build();
    }

    @GET
    @RolesAllowed({"SUBMITTER", "ADMIN"})
    public Response listOwn() {
        Collection<DocumentRecord> docs = store.findByOwner(actorId());
        var arr = Json.createArrayBuilder();
        docs.forEach(d -> arr.add(toDto(d)));
        return Response.ok(arr.build()).build();
    }

    @GET
    @Path("/{id}/verify")
    @RolesAllowed({"SUBMITTER", "VERIFIER", "ADMIN"})
    public Response verify(@PathParam("id") String id) {
        String actor = actorId();
        String corrId = UUID.randomUUID().toString();
        DocumentRecord doc = store.findById(id).orElseThrow(() -> new NotFoundException("Document not found"));

        auditService.record(AuditEventType.DOCUMENT_VERIFY_SUCCESS, actor, corrId, "SUCCESS",
                "Integrity record retrieved for doc " + id);
        JsonObject result = Json.createObjectBuilder()
                .add("id", doc.id())
                .add("filename", doc.filename())
                .add("sha256", doc.sha256Hex())
                .add("sizeBytes", doc.sizeBytes())
                .add("uploadedAt", doc.uploadedAt().toString())
                .add("integrityStatus", "REGISTERED")
                .build();
        return Response.ok(result).build();
    }

    @DELETE
    @Path("/{id}")
    @RolesAllowed("ADMIN")
    public Response delete(@PathParam("id") String id) {
        store.findById(id).orElseThrow(() -> new NotFoundException("Document not found"));
        store.delete(id);
        auditService.record(AuditEventType.DOCUMENT_DELETE, actorId(), UUID.randomUUID().toString(),
                "SUCCESS", "Admin deleted doc " + id);
        return Response.noContent().build();
    }

    private String actorId() {
        return securityContext.getUserPrincipal() != null
                ? securityContext.getUserPrincipal().getName()
                : "anonymous";
    }

    private JsonObject toDto(DocumentRecord doc) {
        return Json.createObjectBuilder()
                .add("id", doc.id())
                .add("filename", doc.filename())
                .add("sha256", doc.sha256Hex())
                .add("sizeBytes", doc.sizeBytes())
                .add("uploadedAt", doc.uploadedAt().toString())
                .build();
    }
}
