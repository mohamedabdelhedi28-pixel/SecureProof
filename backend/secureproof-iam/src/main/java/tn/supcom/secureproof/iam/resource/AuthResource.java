package tn.supcom.secureproof.iam.resource;

import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.validation.Validator;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.Inputs;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.paseto.PasetoV4Public;
import tn.supcom.secureproof.iam.paseto.TokenClaims;
import tn.supcom.secureproof.iam.resource.dto.LoginRequest;
import tn.supcom.secureproof.iam.resource.dto.SessionResponse;
import tn.supcom.secureproof.iam.session.CurrentSession;
import tn.supcom.secureproof.iam.session.LoginThrottle;
import tn.supcom.secureproof.iam.session.SessionCookies;
import tn.supcom.secureproof.iam.session.SessionRevocationList;
import tn.supcom.secureproof.iam.store.InMemoryIdentityStore;

import java.util.Optional;

/**
 * Session endpoints. There is no public self-registration: accounts are created by an
 * administrator (cahier des charges §2.1 / §2.2.1), see AdminUserResource.
 */
@Path("/auth")
@RequestScoped
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    private static final System.Logger LOG = System.getLogger(AuthResource.class.getName());

    @Inject InMemoryIdentityStore identityStore;
    @Inject PasetoV4Public paseto;
    @Inject LoginThrottle throttle;
    @Inject SessionRevocationList revocations;
    @Inject CurrentSession currentSession;
    @Inject ChainedAuditService audit;
    @Inject RequestMetadata requestMetadata;
    @Inject Validator validator;

    @POST
    @Path("/login")
    @PermitAll
    public Response login(LoginRequest request) {
        Inputs.requireValid(validator, request);
        String loginKey = InMemoryIdentityStore.normalizeEmail(request.email());
        AuditContext ctx = AuditContext.from(requestMetadata);

        long lockedFor = throttle.lockedForSeconds(loginKey);
        if (lockedFor > 0) {
            audit.record(AuditEventType.LOGIN_FAILURE, ctx, "FAILURE", "Login refused (locked): " + loginKey);
            throw ProblemException.tooManyRequests(lockedFor);
        }

        Optional<UserAccount> account = identityStore.authenticate(loginKey, request.password().toCharArray());
        if (account.isEmpty()) {
            onFailedLogin(loginKey, ctx);
            // Same answer for unknown email, wrong password and disabled account.
            throw ProblemException.unauthorized("Invalid email or password");
        }

        throttle.recordSuccess(loginKey);
        UserAccount user = account.get();
        if (currentSession.isAuthenticated()) {
            // Previous session in this browser: invalidate it (no session fixation).
            TokenClaims old = currentSession.claims();
            revocations.revoke(old.jti(), old.exp());
        }
        TokenClaims claims = PasetoV4Public.newClaims(user.id(), user.email(), user.role());
        audit.record(AuditEventType.LOGIN_SUCCESS, ctx.withActor(user.id()), "SUCCESS", "Login " + user.email());

        return Response.ok(SessionResponse.of(user, claims.csrf()))
                .cookie(SessionCookies.session(paseto.issue(claims), PasetoV4Public.TTL_SECONDS))
                .build();
    }

    @POST
    @Path("/logout")
    @RolesAllowed({Roles.ADMIN, Roles.EMETTEUR, Roles.DESTINATAIRE, Roles.ANALYSTE})
    public Response logout() {
        TokenClaims claims = currentSession.claims();
        revocations.revoke(claims.jti(), claims.exp());
        audit.record(AuditEventType.LOGOUT, AuditContext.from(requestMetadata), "SUCCESS", "Logout");
        return Response.noContent().cookie(SessionCookies.cleared()).build();
    }

    /** Lets the SPA restore its state (user + CSRF token) after a page reload. */
    @GET
    @Path("/me")
    @RolesAllowed({Roles.ADMIN, Roles.EMETTEUR, Roles.DESTINATAIRE, Roles.ANALYSTE})
    public SessionResponse me() {
        return SessionResponse.of(currentSession.user(), currentSession.claims().csrf());
    }

    private void onFailedLogin(String loginKey, AuditContext ctx) {
        audit.record(AuditEventType.LOGIN_FAILURE, ctx, "FAILURE", "Bad credentials for " + loginKey);
        if (throttle.recordFailure(loginKey)) {
            audit.record(AuditEventType.ACCOUNT_LOCKED, ctx, "FAILURE",
                    "Login " + loginKey + " locked for 15 min after " + LoginThrottle.MAX_FAILURES + " failures");
        }
        if (throttle.recordGlobalFailureAndCheckAlert()) {
            audit.record(AuditEventType.SECURITY_ALERT, ctx, "ALERT",
                    LoginThrottle.ALERT_THRESHOLD + "+ failed logins in 5 min (possible credential stuffing)");
            LOG.log(System.Logger.Level.WARNING, "SECURITY ALERT: burst of failed logins (S-01)");
        }
    }
}
