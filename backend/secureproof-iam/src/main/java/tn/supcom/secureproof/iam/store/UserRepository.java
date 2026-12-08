package tn.supcom.secureproof.iam.store;

import tn.supcom.secureproof.iam.model.UserAccount;

import java.util.List;
import java.util.Optional;

/**
 * Persistence of accounts. Production: {@link JpaUserRepository} (MySQL).
 * Business rules (hashing, last-admin guard, normalisation) live in {@link IdentityStore}.
 */
public interface UserRepository {

    Optional<UserAccount> findById(String id);

    /** @param normalizedEmail already trimmed and lower-cased */
    Optional<UserAccount> findByEmail(String normalizedEmail);

    /** Oldest first. */
    List<UserAccount> findAll();

    /** @throws IllegalArgumentException if the email is already used */
    void insert(UserAccount account);

    /** Saves role and enabled flag. @throws java.util.NoSuchElementException if the id is unknown */
    UserAccount update(UserAccount account);

    /**
     * Counts enabled administrators and, in a transaction, locks their rows until commit,
     * so two concurrent demotions cannot both see "2 admins left" (last-admin guard).
     */
    long lockAndCountEnabledAdmins();

    boolean anyAdmin();
}
