package tn.supcom.secureproof.iam.session;

/**
 * Token ids (jti) invalidated before their natural expiry: logout, renewal, new login.
 * Production: {@link JpaSessionRevocationList} — revocations survive a restart and are
 * shared by every node using the same database.
 */
public interface SessionRevocationList {

    /** Idempotent. @param expiresAtEpochSeconds after this instant the entry is useless and may be purged */
    void revoke(String jti, long expiresAtEpochSeconds);

    boolean isRevoked(String jti);
}
