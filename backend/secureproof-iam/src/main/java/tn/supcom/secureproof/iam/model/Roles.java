package tn.supcom.secureproof.iam.model;

/**
 * Compile-time constants for {@code @RolesAllowed}, kept in sync with {@link UserRole}
 * (checked by a unit test).
 */
public final class Roles {

    public static final String ADMIN = "ADMIN";
    public static final String EMETTEUR = "EMETTEUR";
    public static final String DESTINATAIRE = "DESTINATAIRE";
    public static final String ANALYSTE = "ANALYSTE";

    private Roles() {}
}
