package tn.supcom.secureproof.iam.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.iam.validation.CommonPasswords;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.Inputs;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.resource.dto.ChangeRoleRequest;
import tn.supcom.secureproof.iam.resource.dto.ChangeStatusRequest;
import tn.supcom.secureproof.iam.resource.dto.CreateUserRequest;
import tn.supcom.secureproof.iam.resource.dto.UserDto;
import tn.supcom.secureproof.iam.session.CurrentSession;
import tn.supcom.secureproof.iam.store.IdentityStore;

import java.time.Duration;
import java.util.List;

/**
 * Account administration (cahier des charges §2.2.1), ADMIN only (E-01).
 * Changing a role or disabling an account requires a recent login (SEC-AUTH-07).
 */
@Path("/admin/users")
@RequestScoped
@RolesAllowed(Roles.ADMIN)
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class AdminUserResource {

    static final Duration RECENT_AUTH = Duration.ofMinutes(10);

    @Inject IdentityStore identityStore;
    @Inject CurrentSession currentSession;
    @Inject ChainedAuditService audit;
    @Inject RequestMetadata requestMetadata;
    @Inject Validator validator;

    @GET
    public List<UserDto> list() {
        return identityStore.findAll().stream().map(UserDto::of).toList();
    }

    @POST
    public Response create(CreateUserRequest request) {
        Inputs.requireValid(validator, request);
        if (CommonPasswords.contains(request.password())) {
            throw ProblemException.badRequest("This password is too common; choose another one");
        }
        UserAccount created;
        try {
            created = identityStore.create(request.email(), request.password().toCharArray(), request.role());
        } catch (IllegalArgumentException e) {
            throw ProblemException.conflict("An account already exists for this email");
        }
        audit.record(AuditEventType.USER_CREATED, AuditContext.from(requestMetadata), "SUCCESS",
                "Created " + created.id() + " (" + created.email() + ") with role " + created.role());
        return Response.status(Response.Status.CREATED).entity(UserDto.of(created)).build();
    }

    @PATCH
    @Path("/{id}/role")
    public UserDto changeRole(@PathParam("id") String id, ChangeRoleRequest request) {
        Inputs.requireValid(validator, request);
        UserAccount target = loadOtherAccount(id);
        currentSession.requireRecentAuthentication(RECENT_AUTH);
        UserAccount updated = guardLastAdmin(() -> identityStore.updateRole(target.id(), request.role()));
        audit.record(AuditEventType.USER_ROLE_CHANGED, AuditContext.from(requestMetadata), "SUCCESS",
                "Role of " + target.id() + ": " + target.role() + " -> " + updated.role());
        return UserDto.of(updated);
    }

    @PATCH
    @Path("/{id}/status")
    public UserDto changeStatus(@PathParam("id") String id, ChangeStatusRequest request) {
        Inputs.requireValid(validator, request);
        UserAccount target = loadOtherAccount(id);
        currentSession.requireRecentAuthentication(RECENT_AUTH);
        UserAccount updated = guardLastAdmin(() -> identityStore.updateEnabled(target.id(), request.enabled()));
        audit.record(AuditEventType.USER_STATUS_CHANGED, AuditContext.from(requestMetadata), "SUCCESS",
                (updated.enabled() ? "Enabled " : "Disabled ") + target.id());
        return UserDto.of(updated);
    }

    /** Admins cannot change their own role/status: avoids locking themselves out by mistake. */
    private UserAccount loadOtherAccount(String rawId) {
        String id = Inputs.requireUuid(rawId);
        UserAccount target = identityStore.findById(id).orElseThrow(ProblemException::notFound);
        if (target.id().equals(currentSession.userId())) {
            throw ProblemException.forbidden("Administrators cannot change their own role or status");
        }
        return target;
    }

    private static UserAccount guardLastAdmin(java.util.function.Supplier<UserAccount> change) {
        try {
            return change.get();
        } catch (IllegalStateException e) {
            throw ProblemException.conflict("At least one enabled administrator must remain");
        }
    }
}
