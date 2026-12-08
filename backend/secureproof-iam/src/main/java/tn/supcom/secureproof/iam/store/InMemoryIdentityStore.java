package tn.supcom.secureproof.iam.store;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.iam.crypto.Argon2idHasher;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory account store.
 * TODO (phase 2): replace with JPA + MySQL (same public methods).
 *
 * Initial administrator (no credentials in source code, I-03):
 *  - {@code secureproof.admin.email} / {@code secureproof.admin.password} if configured;
 *  - otherwise, in dev mode only, a random password is generated and logged once.
 */
@ApplicationScoped
public class InMemoryIdentityStore {

    public static final String ADMIN_EMAIL_SETTING = "secureproof.admin.email";
    public static final String ADMIN_PASSWORD_SETTING = "secureproof.admin.password";

    private static final System.Logger LOG = System.getLogger(InMemoryIdentityStore.class.getName());
    /** Verified against when the email is unknown, so both paths cost one Argon2id run. */
    private static final String DUMMY_HASH = Argon2idHasher.hash("dummy-password-for-timing".toCharArray());

    private final ConcurrentHashMap<String, UserAccount> byEmail = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, UserAccount> byId = new ConcurrentHashMap<>();

    @PostConstruct
    void seedInitialAdmin() {
        Optional<String> email = Settings.get(ADMIN_EMAIL_SETTING);
        Optional<String> password = Settings.get(ADMIN_PASSWORD_SETTING);
        if (email.isPresent() && password.isPresent()) {
            create(email.get(), password.get().toCharArray(), UserRole.ADMIN);
            return;
        }
        if (Settings.isDevMode()) {
            String generated = randomPassword();
            create("admin@secureproof.local", generated.toCharArray(), UserRole.ADMIN);
            LOG.log(System.Logger.Level.WARNING,
                    "DEV MODE: initial admin admin@secureproof.local created with generated password: {0}",
                    generated);
            return;
        }
        LOG.log(System.Logger.Level.WARNING,
                "No initial admin configured ({0} / {1}): nobody can administrate accounts.",
                ADMIN_EMAIL_SETTING, ADMIN_PASSWORD_SETTING);
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** @throws IllegalArgumentException if the email is already used. */
    public UserAccount create(String email, char[] password, UserRole role) {
        String normalized = normalizeEmail(email);
        UserAccount account = new UserAccount(UUID.randomUUID().toString(), normalized,
                Argon2idHasher.hash(password), role, true, Instant.now());
        if (byEmail.putIfAbsent(normalized, account) != null) {
            throw new IllegalArgumentException("Email already registered");
        }
        byId.put(account.id(), account);
        return account;
    }

    /**
     * Same cost and same empty result for: unknown email, wrong password, disabled account
     * (prevents account enumeration through content or timing).
     */
    public Optional<UserAccount> authenticate(String email, char[] password) {
        UserAccount account = byEmail.get(normalizeEmail(email));
        if (account == null) {
            Argon2idHasher.verify(password, DUMMY_HASH);
            return Optional.empty();
        }
        boolean ok = Argon2idHasher.verify(password, account.hashedPassword());
        return ok && account.enabled() ? Optional.of(account) : Optional.empty();
    }

    public Optional<UserAccount> findById(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    public List<UserAccount> findAll() {
        return byId.values().stream().sorted(Comparator.comparing(UserAccount::createdAt)).toList();
    }

    public long countEnabledAdmins() {
        return byId.values().stream().filter(a -> a.enabled() && a.role() == UserRole.ADMIN).count();
    }

    /** @throws IllegalStateException if this would leave no enabled administrator. */
    public synchronized UserAccount updateRole(String id, UserRole role) {
        return replaceKeepingAnAdmin(findById(id).orElseThrow().withRole(role));
    }

    /** @throws IllegalStateException if this would leave no enabled administrator. */
    public synchronized UserAccount updateEnabled(String id, boolean enabled) {
        return replaceKeepingAnAdmin(findById(id).orElseThrow().withEnabled(enabled));
    }

    private UserAccount replaceKeepingAnAdmin(UserAccount updated) {
        UserAccount current = byId.get(updated.id());
        boolean wasActiveAdmin = current.enabled() && current.role() == UserRole.ADMIN;
        boolean staysActiveAdmin = updated.enabled() && updated.role() == UserRole.ADMIN;
        if (wasActiveAdmin && !staysActiveAdmin && countEnabledAdmins() <= 1) {
            throw new IllegalStateException("The last enabled administrator cannot be removed");
        }
        return replace(updated);
    }

    private UserAccount replace(UserAccount updated) {
        byId.put(updated.id(), updated);
        byEmail.put(updated.email(), updated);
        return updated;
    }

    private static String randomPassword() {
        byte[] b = new byte[18];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}
