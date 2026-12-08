package tn.supcom.secureproof.iam.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.iam.crypto.Argon2idHasher;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Account management rules, on top of a {@link UserRepository} (MySQL in production).
 *
 * Initial administrator (no credentials in source code, I-03), created once at startup by
 * {@link InitialAdminSeeder} if it does not exist yet:
 *  - {@code secureproof.admin.email} / {@code secureproof.admin.password} if configured;
 *  - otherwise, in dev mode only and if there is no administrator at all, a random
 *    password is generated and logged once.
 * An existing account is never modified by the seeding (a restart does not reset a password).
 */
@ApplicationScoped
public class IdentityStore {

    public static final String ADMIN_EMAIL_SETTING = "secureproof.admin.email";
    public static final String ADMIN_PASSWORD_SETTING = "secureproof.admin.password";
    static final String DEV_ADMIN_EMAIL = "admin@secureproof.local";

    private static final System.Logger LOG = System.getLogger(IdentityStore.class.getName());
    /** Verified against when the email is unknown, so both paths cost one Argon2id run. */
    private static final String DUMMY_HASH = Argon2idHasher.hash("dummy-password-for-timing".toCharArray());

    @Inject
    UserRepository users;

    public IdentityStore() {
        // for CDI
    }

    /** For tests outside the container. */
    public IdentityStore(UserRepository users) {
        this.users = users;
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** @throws IllegalArgumentException if the email is already used. */
    @Transactional
    public UserAccount create(String email, char[] password, UserRole role) {
        UserAccount account = new UserAccount(UUID.randomUUID().toString(), normalizeEmail(email),
                Argon2idHasher.hash(password), role, true,
                // the database keeps microseconds: same value before and after a reload
                Instant.now().truncatedTo(ChronoUnit.MICROS));
        users.insert(account);
        return account;
    }

    /**
     * Same cost and same empty result for: unknown email, wrong password, disabled account
     * (prevents account enumeration through content or timing).
     */
    public Optional<UserAccount> authenticate(String email, char[] password) {
        Optional<UserAccount> account = users.findByEmail(normalizeEmail(email));
        if (account.isEmpty()) {
            Argon2idHasher.verify(password, DUMMY_HASH);
            return Optional.empty();
        }
        boolean ok = Argon2idHasher.verify(password, account.get().hashedPassword());
        return ok && account.get().enabled() ? account : Optional.empty();
    }

    public Optional<UserAccount> findById(String id) {
        return users.findById(id);
    }

    public List<UserAccount> findAll() {
        return users.findAll();
    }

    /**
     * @throws IllegalStateException if this would leave no enabled administrator.
     * @throws java.util.NoSuchElementException if the id is unknown.
     */
    @Transactional
    public UserAccount updateRole(String id, UserRole role) {
        return changeKeepingAnAdmin(id, a -> a.withRole(role));
    }

    /**
     * @throws IllegalStateException if this would leave no enabled administrator.
     * @throws java.util.NoSuchElementException if the id is unknown.
     */
    @Transactional
    public UserAccount updateEnabled(String id, boolean enabled) {
        return changeKeepingAnAdmin(id, a -> a.withEnabled(enabled));
    }

    /**
     * Runs in one transaction: the admin rows stay locked from the count to the commit,
     * so two administrators demoting each other at the same time cannot both succeed.
     */
    private UserAccount changeKeepingAnAdmin(String id, UnaryOperator<UserAccount> change) {
        long enabledAdmins = users.lockAndCountEnabledAdmins();
        UserAccount current = users.findById(id).orElseThrow();
        UserAccount updated = change.apply(current);
        if (isActiveAdmin(current) && !isActiveAdmin(updated) && enabledAdmins <= 1) {
            throw new IllegalStateException("The last enabled administrator cannot be removed");
        }
        return users.update(updated);
    }

    private static boolean isActiveAdmin(UserAccount a) {
        return a.enabled() && a.role() == UserRole.ADMIN;
    }

    /** Idempotent: safe to call at every startup. */
    @Transactional
    public void seedInitialAdmin() {
        Optional<String> email = Settings.get(ADMIN_EMAIL_SETTING);
        Optional<String> password = Settings.get(ADMIN_PASSWORD_SETTING);
        if (email.isPresent() && password.isPresent()) {
            if (users.findByEmail(normalizeEmail(email.get())).isEmpty()) {
                create(email.get(), password.get().toCharArray(), UserRole.ADMIN);
                LOG.log(System.Logger.Level.INFO, "Initial administrator created from configuration");
            }
            return;
        }
        if (users.anyAdmin()) {
            return;
        }
        if (Settings.isDevMode()) {
            String generated = randomPassword();
            create(DEV_ADMIN_EMAIL, generated.toCharArray(), UserRole.ADMIN);
            LOG.log(System.Logger.Level.WARNING,
                    "DEV MODE: initial admin {0} created with generated password: {1}",
                    DEV_ADMIN_EMAIL, generated);
            return;
        }
        LOG.log(System.Logger.Level.WARNING,
                "No administrator and none configured ({0} / {1}): nobody can administrate accounts.",
                ADMIN_EMAIL_SETTING, ADMIN_PASSWORD_SETTING);
    }

    private static String randomPassword() {
        byte[] b = new byte[18];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}
