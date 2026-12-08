package tn.supcom.secureproof.iam.store;

import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Test double of {@link UserRepository}. The JPA version is tested against H2 in secureproof-api. */
public class InMemoryUserRepository implements UserRepository {

    private final ConcurrentHashMap<String, UserAccount> byId = new ConcurrentHashMap<>();

    @Override
    public Optional<UserAccount> findById(String id) {
        return id == null ? Optional.empty() : Optional.ofNullable(byId.get(id));
    }

    @Override
    public Optional<UserAccount> findByEmail(String normalizedEmail) {
        return byId.values().stream().filter(a -> a.email().equals(normalizedEmail)).findFirst();
    }

    @Override
    public List<UserAccount> findAll() {
        return byId.values().stream().sorted(Comparator.comparing(UserAccount::createdAt)).toList();
    }

    @Override
    public synchronized void insert(UserAccount account) {
        if (findByEmail(account.email()).isPresent()) {
            throw new IllegalArgumentException("Email already registered");
        }
        byId.put(account.id(), account);
    }

    @Override
    public UserAccount update(UserAccount account) {
        if (!byId.containsKey(account.id())) throw new NoSuchElementException();
        byId.put(account.id(), account);
        return account;
    }

    @Override
    public long lockAndCountEnabledAdmins() {
        return byId.values().stream().filter(a -> a.enabled() && a.role() == UserRole.ADMIN).count();
    }

    @Override
    public boolean anyAdmin() {
        return byId.values().stream().anyMatch(a -> a.role() == UserRole.ADMIN);
    }
}
