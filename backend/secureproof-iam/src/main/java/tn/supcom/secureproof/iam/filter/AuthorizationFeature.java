package tn.supcom.secureproof.iam.filter;

import jakarta.annotation.Priority;
import jakarta.enterprise.inject.spi.CDI;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.DynamicFeature;
import jakarta.ws.rs.container.ResourceInfo;
import jakarta.ws.rs.core.FeatureContext;
import jakarta.ws.rs.ext.Provider;
import tn.supcom.secureproof.audit.AuditContext;
import tn.supcom.secureproof.audit.AuditEventType;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.web.ProblemException;
import tn.supcom.secureproof.common.web.RequestMetadata;

/**
 * Enforces {@code @RolesAllowed / @PermitAll / @DenyAll} on every JAX-RS resource method,
 * with deny-by-default for unannotated methods.
 *
 * Why not rely on the container: on WildFly, RESTEasy only enforces these annotations on
 * plain CDI resources when {@code resteasy.role.based.security=true}, and it would not
 * deny unannotated methods. Doing it here makes the policy explicit and unit-testable.
 */
@Provider
public class AuthorizationFeature implements DynamicFeature {

    @Override
    public void configure(ResourceInfo resourceInfo, FeatureContext context) {
        AccessRule rule = AccessRule.of(resourceInfo.getResourceMethod(), resourceInfo.getResourceClass());
        String target = resourceInfo.getResourceClass().getSimpleName() + "#"
                + resourceInfo.getResourceMethod().getName();
        context.register(new AuthorizationFilter(rule, target), Priorities.AUTHORIZATION);
    }

    @Priority(Priorities.AUTHORIZATION)
    static final class AuthorizationFilter implements ContainerRequestFilter {

        private final AccessRule rule;
        private final String target;

        AuthorizationFilter(AccessRule rule, String target) {
            this.rule = rule;
            this.target = target;
        }

        @Override
        public void filter(ContainerRequestContext ctx) {
            switch (rule.decide(ctx.getSecurityContext())) {
                case ALLOW -> { }
                case UNAUTHENTICATED -> throw ProblemException.unauthorized("Authentication required");
                case FORBIDDEN -> {
                    auditDenied();
                    throw ProblemException.forbidden("You do not have permission to perform this action");
                }
            }
        }

        private void auditDenied() {
            try {
                RequestMetadata meta = CDI.current().select(RequestMetadata.class).get();
                CDI.current().select(ChainedAuditService.class).get().record(AuditEventType.ACCESS_DENIED,
                        new AuditContext(meta.actorId(), meta.requestId(), meta.clientIp()),
                        "FAILURE", "Role not allowed on " + target);
            } catch (RuntimeException e) {
                // Outside a CDI container (unit tests): auditing is best effort here.
            }
        }
    }
}
