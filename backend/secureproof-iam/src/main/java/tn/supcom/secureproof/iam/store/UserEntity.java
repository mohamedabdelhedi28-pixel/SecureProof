package tn.supcom.secureproof.iam.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import java.time.Instant;

/**
 * Table {@code users}. Only used inside the persistence layer: the rest of the code works
 * with the immutable {@link UserAccount} record.
 *
 * The role is stored as plain text (not a MySQL ENUM) so the schema stays portable and a
 * new role only needs the CHECK constraint to be extended.
 */
@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    @Column(name = "id", length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "email", length = 254, nullable = false, unique = true, updatable = false)
    private String email;

    @Column(name = "password_hash", length = 255, nullable = false)
    private String passwordHash;

    @Column(name = "role", length = 16, nullable = false)
    private String role;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Optimistic locking: two concurrent admin edits of the same account cannot silently overwrite each other. */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    protected UserEntity() {
        // for JPA
    }

    static UserEntity from(UserAccount a) {
        UserEntity e = new UserEntity();
        e.id = a.id();
        e.email = a.email();
        e.passwordHash = a.hashedPassword();
        e.role = a.role().name();
        e.enabled = a.enabled();
        e.createdAt = a.createdAt();
        return e;
    }

    /** Copies the mutable attributes (role, status). Id, email, hash and creation date never change here. */
    void apply(UserAccount a) {
        this.role = a.role().name();
        this.enabled = a.enabled();
    }

    UserAccount toModel() {
        return new UserAccount(id, email, passwordHash, UserRole.valueOf(role), enabled, createdAt);
    }
}
