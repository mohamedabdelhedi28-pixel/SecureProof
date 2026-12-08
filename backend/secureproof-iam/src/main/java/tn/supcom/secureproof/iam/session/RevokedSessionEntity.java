package tn.supcom.secureproof.iam.session;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Table {@code revoked_sessions}. */
@Entity
@Table(name = "revoked_sessions")
public class RevokedSessionEntity {

    @Id
    @Column(name = "jti", length = 64, nullable = false, updatable = false)
    private String jti;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private long expiresAt;

    protected RevokedSessionEntity() {
        // for JPA
    }

    RevokedSessionEntity(String jti, long expiresAt) {
        this.jti = jti;
        this.expiresAt = expiresAt;
    }
}
