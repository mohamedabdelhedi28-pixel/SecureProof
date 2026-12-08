package tn.supcom.secureproof.iam.model;

/**
 * The four actors of the cahier des charges (§2.1).
 *
 * ADMIN        manages accounts and roles, reads the audit log.
 * EMETTEUR     imports documents, chooses recipients, generates protected copies.
 * DESTINATAIRE downloads only the copies assigned to them.
 * ANALYSTE     submits suspect documents and reads investigation reports.
 */
public enum UserRole {
    ADMIN, EMETTEUR, DESTINATAIRE, ANALYSTE
}
