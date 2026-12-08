package tn.supcom.secureproof.iam.filter;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;
import tn.supcom.secureproof.iam.paseto.TokenClaims;

import java.util.List;

/** Applies {@link CsrfPolicy} after authentication, before authorization. */
@Provider
@ApplicationScoped
@Priority(Priorities.AUTHENTICATION + 100)
public class CsrfFilter implements ContainerRequestFilter {

    public static final String HEADER = "X-CSRF-Token";
    public static final String ALLOWED_ORIGINS_SETTING = "secureproof.cors.allowed-origins";

    private static final List<String> PROD_DEFAULT_ORIGINS =
            List.of("https://secureproof.local", "https://www.secureproof.local");
    private static final List<String> DEV_DEFAULT_ORIGINS =
            List.of("http://localhost:5173", "https://localhost:5173",
                    "https://secureproof.local", "https://www.secureproof.local");

    @Inject ChainedAuditService audit;
    @Inject RequestMetadata requestMetadata;
    @Context ResourceInfo resourceInfo;

    private List<String> allowedOrigins;

    @PostConstruct
    void init() {
        allowedOrigins = Settings.getList(ALLOWED_ORIGINS_SETTING,
                Settings.isDevMode() ? DEV_DEFAULT_ORIGINS : PROD_DEFAULT_ORIGINS);
    }

    @Override
    public void filter(ContainerRequestContext ctx) {
        boolean publicEndpoint = resourceInfo != null && resourceInfo.getResourceMethod() != null
                && AccessRule.of(resourceInfo.getResourceMethod(), resourceInfo.getResourceClass()).isPublic();
        TokenClaims session = (TokenClaims) ctx.getProperty(PasetoAuthFilter.CLAIMS_PROPERTY);

        CsrfPolicy.Verdict verdict = CsrfPolicy.check(ctx.getMethod(), ctx.getHeaderString("Origin"),
                ctx.getHeaderString(HEADER), session, publicEndpoint, allowedOrigins);
        if (verdict == CsrfPolicy.Verdict.OK) return;

        audit.record(AuditEventType.CSRF_REJECTED,
                new AuditContext(requestMetadata.actorId(), requestMetadata.requestId(), requestMetadata.clientIp()),
                "FAILURE", verdict + " on " + ctx.getMethod() + " " + ctx.getUriInfo().getPath());
        // Same message for both cases: do not tell an attacker which check failed.
        throw ProblemException.forbidden("Missing or invalid CSRF protection");
    }
}
