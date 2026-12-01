package tn.supcom.secureproof.iam.resource;

import jakarta.annotation.security.PermitAll;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.paseto.PasetoV4Public;
import tn.supcom.secureproof.iam.paseto.TokenClaims;
import tn.supcom.secureproof.iam.resource.dto.LoginRequest;
import tn.supcom.secureproof.iam.resource.dto.RegisterRequest;
import tn.supcom.secureproof.iam.resource.dto.TokenResponse;
import tn.supcom.secureproof.iam.store.InMemoryIdentityStore;

import java.util.Optional;

@Path("/auth")
@RequestScoped
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class AuthResource {

    @Inject
    InMemoryIdentityStore identityStore;

    @Inject
    PasetoV4Public pasetoProvider;

    @POST
    @Path("/register")
    @PermitAll
    public Response register(RegisterRequest req) {
        try {
            UserAccount account = identityStore.register(
                    req.email(), req.password().toCharArray(), UserRole.SUBMITTER);
            TokenClaims claims = PasetoV4Public.newClaims(account.id(), account.email(), account.role());
            return Response.status(Response.Status.CREATED)
                    .entity(new TokenResponse(pasetoProvider.issue(claims)))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new WebApplicationException(Response.Status.CONFLICT);
        }
    }

    @POST
    @Path("/login")
    @PermitAll
    public Response login(LoginRequest req) {
        Optional<UserAccount> account = identityStore.authenticate(
                req.email(), req.password().toCharArray());
        if (account.isEmpty()) {
            // Identical response for unknown email or wrong password — prevents account enumeration
            throw new WebApplicationException(Response.Status.UNAUTHORIZED);
        }
        UserAccount user = account.get();
        TokenClaims claims = PasetoV4Public.newClaims(user.id(), user.email(), user.role());
        return Response.ok(new TokenResponse(pasetoProvider.issue(claims))).build();
    }
}
