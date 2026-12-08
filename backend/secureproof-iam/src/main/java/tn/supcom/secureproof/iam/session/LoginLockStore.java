package tn.supcom.secureproof.iam.session;

import java.util.OptionalLong;

/**
 * Persistent login locks (S-01): a restart must not unlock an account under attack.
 * Keys are SHA-256 hashes of the login, never the login itself.
 * Production: {@link JpaLoginLockStore}.
 */
public interface LoginLockStore {

    /** @return end of the lock (epoch ms), if any — possibly already in the past */
    OptionalLong lockedUntil(String keyHash);

    void lock(String keyHash, long untilEpochMs);

    void unlock(String keyHash);
}
