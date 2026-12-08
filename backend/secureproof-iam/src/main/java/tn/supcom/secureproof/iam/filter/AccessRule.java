package tn.supcom.secureproof.iam.filter;

import jakarta.annotation.security.DenyAll;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.core.SecurityContext;

import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.util.Set;

/**
 * Authorization rule of one resource method — deny by default (E-01, SEC-AUTHZ-01).
 *
 * Resolution follows Jakarta Annotations: a method-level annotation overrides the class.
 * No annotation at either level means DENY. If several are present on the same element
 * the most restrictive wins (DenyAll, then RolesAllowed, then PermitAll).
 */
public record AccessRule(Kind kind, Set<String> roles) {

    public enum Kind { PERMIT_ALL, ROLES_ALLOWED, DENY_ALL, DEFAULT_DENY }

    public enum Decision { ALLOW, UNAUTHENTICATED, FORBIDDEN }

    public static AccessRule of(Method method, Class<?> resourceClass) {
        AccessRule fromMethod = fromElement(method);
        if (fromMethod != null) return fromMethod;
        AccessRule fromClass = resourceClass == null ? null : fromElement(resourceClass);
        return fromClass != null ? fromClass : new AccessRule(Kind.DEFAULT_DENY, Set.of());
    }

    private static AccessRule fromElement(AnnotatedElement e) {
        if (e == null) return null;
        if (e.isAnnotationPresent(DenyAll.class)) return new AccessRule(Kind.DENY_ALL, Set.of());
        RolesAllowed ra = e.getAnnotation(RolesAllowed.class);
        if (ra != null) return new AccessRule(Kind.ROLES_ALLOWED, Set.of(ra.value()));
        if (e.isAnnotationPresent(PermitAll.class)) return new AccessRule(Kind.PERMIT_ALL, Set.of());
        return null;
    }

    public boolean isPublic() {
        return kind == Kind.PERMIT_ALL;
    }

    public Decision decide(SecurityContext sc) {
        boolean authenticated = sc != null && sc.getUserPrincipal() != null;
        return switch (kind) {
            case PERMIT_ALL -> Decision.ALLOW;
            case DENY_ALL, DEFAULT_DENY -> authenticated ? Decision.FORBIDDEN : Decision.UNAUTHENTICATED;
            case ROLES_ALLOWED -> {
                if (!authenticated) yield Decision.UNAUTHENTICATED;
                yield roles.stream().anyMatch(sc::isUserInRole) ? Decision.ALLOW : Decision.FORBIDDEN;
            }
        };
    }
}
