package tn.supcom.secureproof.api.resource;

import jakarta.annotation.security.RolesAllowed;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import tn.supcom.secureproof.api.store.DashboardRepository;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.AuditQuery;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.iam.model.Roles;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;
import tn.supcom.secureproof.iam.session.CurrentSession;
import tn.supcom.secureproof.iam.store.UserRepository;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Traceability indicators of the connected account (EF-20). The scope is chosen from the
 * role held by the account, never from a request parameter.
 */
@Path("/dashboard")
@RequestScoped
@Produces(MediaType.APPLICATION_JSON)
public class DashboardResource {

    @Inject DashboardRepository dashboard;
    @Inject UserRepository users;
    @Inject ChainedAuditService audit;
    @Inject CurrentSession currentSession;

    @GET
    @RolesAllowed({Roles.ADMIN, Roles.EMETTEUR, Roles.DESTINATAIRE, Roles.ANALYSTE})
    public JsonObject indicators() {
        String role;
        Map<String, Long> values;
        if (currentSession.hasRole(UserRole.ADMIN)) {
            role = Roles.ADMIN;
            values = administration();
        } else if (currentSession.hasRole(UserRole.EMETTEUR)) {
            role = Roles.EMETTEUR;
            values = dashboard.issuer(currentSession.userId());
        } else if (currentSession.hasRole(UserRole.ANALYSTE)) {
            role = Roles.ANALYSTE;
            values = dashboard.analyst();
        } else {
            role = Roles.DESTINATAIRE;
            values = dashboard.recipient(currentSession.userId());
        }
        var indicators = Json.createObjectBuilder();
        values.forEach(indicators::add);
        return Json.createObjectBuilder().add("role", role).add("indicators", indicators).build();
    }

    private Map<String, Long> administration() {
        List<UserAccount> accounts = users.findAll();
        long enabled = accounts.stream().filter(UserAccount::enabled).count();
        Instant dayAgo = Instant.now().minus(Duration.ofHours(24));
        Map<String, Long> m = new LinkedHashMap<>();
        m.put("activeAccounts", enabled);
        m.put("disabledAccounts", accounts.size() - enabled);
        m.putAll(dashboard.platform());
        m.put("auditEvents", audit.count());
        m.put("accessDeniedLast24h", audit.count(AuditQuery.since(AuditEventType.ACCESS_DENIED, dayAgo)));
        m.put("securityAlertsLast24h", audit.count(AuditQuery.since(AuditEventType.SECURITY_ALERT, dayAgo)));
        return m;
    }
}
