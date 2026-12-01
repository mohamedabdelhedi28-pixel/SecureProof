package tn.supcom.secureproof.iam.store;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.iam.crypto.Argon2idHasher;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory user store. TODO: replace with JPA + MySQL 9.x before production.
 * Admin seed account is for dev only; prod credentials must come from Elytron Credential Store.
 */
@ApplicationScoped
public class InMemoryIdentityStore {

    private final ConcurrentHashMap<String, UserAccount> byEmail = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, UserAccount> byId = new ConcurrentHashMap<>();

    @PostConstruct
    void seedDevAdmin() {
        doRegister("admin@secureproof.local", "Admin@SecureProof2026!".toCharArray(), UserRole.ADMIN);
    }

    public UserAccount register(String email, char[] password, UserRole role) {
        if (byEmail.containsKey(email)) {
            throw new IllegalArgumentException("Email already registered");
        }
        return doRegister(email, password, role);
    }

    public Optional<UserAccount> authenticate(String email, char[] password) {
        UserAccount account = byEmail.get(email);
        if (account == null) {
            Argon2idHasher.hash(password); // dummy hash — constant-time response
            return Optional.empty();
        }
        if (!Argon2idHasher.verify(password, account.hashedPassword())) {
            return Optional.empty();
        }
        return Optional.of(account);
    }

    public Optional<UserAccount> findById(String id) {
        return Optional.ofNullable(byId.get(id));
    }

    private UserAccount doRegister(String email, char[] password, UserRole role) {
        String id = UUID.randomUUID().toString();
        String hash = Argon2idHasher.hash(password);
        UserAccount account = new UserAccount(id, email, hash, role);
        byEmail.put(email, account);
        byId.put(id, account);
        return account;
    }
}
