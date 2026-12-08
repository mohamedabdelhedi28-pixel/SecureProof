package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.store.UserRepository;

/**
 * The accounts an issuer may select as recipients (EF-11): enabled DESTINATAIRE accounts,
 * id and email only (nothing else about the account is disclosed).
 */
@Path("/recipients")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class RecipientResource {

    @Inject UserRepository users;

    @GET
    @RolesAllowed({Roles.EMETTEUR, Roles.ADMIN})
    public Response list() {
        var arr = Json.createArrayBuilder();
        users.findAll().stream()
                .filter(u -> u.enabled() && u.role() == UserRole.DESTINATAIRE)
                .forEach(u -> arr.add(Json.createObjectBuilder().add("id", u.id()).add("email", u.email())));
        return Response.ok(arr.build()).build();
    }
}
