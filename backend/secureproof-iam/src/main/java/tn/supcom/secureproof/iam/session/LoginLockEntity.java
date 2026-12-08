package tn.supcom.secureproof.iam.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table {@code login_locks}. */
@Entity
@Table(name = "login_locks")
public class LoginLockEntity {

    @Id
    @Column(name = "key_hash", length = 64, nullable = false, updatable = false)
    private String keyHash;

    @Column(name = "locked_until", nullable = false)
    private long lockedUntil;

    protected LoginLockEntity() {
        // for JPA
    }

    LoginLockEntity(String keyHash, long lockedUntil) {
        this.keyHash = keyHash;
        this.lockedUntil = lockedUntil;
    }

    long lockedUntil() {
        return lockedUntil;
    }

    void extendTo(long until) {
        this.lockedUntil = Math.max(lockedUntil, until);
    }
}
