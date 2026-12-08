package tn.supcom.secureproof.iam.model;

import java.time.Instant;

public record UserAccount(
        String id,
        String email,
        String hashedPassword,
        UserRole role,
        boolean enabled,
        Instant createdAt
) {

    public UserAccount withRole(UserRole newRole) {
        return new UserAccount(id, email, hashedPassword, newRole, enabled, createdAt);
    }

    public UserAccount withEnabled(boolean newEnabled) {
        return new UserAccount(id, email, hashedPassword, role, newEnabled, createdAt);
    }

    /** Never print the password hash, even in debug output. */
    @Override
    public String toString() {
        return "UserAccount[id=" + id + ", role=" + role + ", enabled=" + enabled + "]";
    }
}
