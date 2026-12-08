package tn.supcom.secureproof.iam.store;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import tn.supcom.secureproof.iam.model.UserAccount;
import tn.supcom.secureproof.iam.model.UserRole;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

/**
 * MySQL implementation. Only JPQL with bound parameters: no string concatenation in
 * queries, hence no SQL injection (T-04).
 */
@ApplicationScoped
public class JpaUserRepository implements UserRepository {

    @PersistenceContext
    EntityManager em;

    public JpaUserRepository() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaUserRepository(EntityManager em) {
        this.em = em;
    }

    @Override
    public Optional<UserAccount> findById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(em.find(UserEntity.class, id)).map(UserEntity::toModel);
    }

    @Override
    public Optional<UserAccount> findByEmail(String normalizedEmail) {
        return em.createQuery("SELECT u FROM UserEntity u WHERE u.email = :email", UserEntity.class)
                .setParameter("email", normalizedEmail)
                .getResultStream()
                .findFirst()
                .map(UserEntity::toModel);
    }

    @Override
    public List<UserAccount> findAll() {
        return em.createQuery("SELECT u FROM UserEntity u ORDER BY u.createdAt, u.id", UserEntity.class)
                .getResultStream()
                .map(UserEntity::toModel)
                .toList();
    }

    @Override
    @Transactional
    public void insert(UserAccount account) {
        if (findByEmail(account.email()).isPresent()) {
            throw new IllegalArgumentException("Email already registered");
        }
        try {
            em.persist(UserEntity.from(account));
            em.flush(); // surface a concurrent duplicate (unique constraint) here, not at commit
        } catch (PersistenceException e) {
            throw new IllegalArgumentException("Email already registered", e);
        }
    }

    @Override
    @Transactional
    public UserAccount update(UserAccount account) {
        UserEntity entity = em.find(UserEntity.class, account.id());
        if (entity == null) throw new NoSuchElementException();
        entity.apply(account);
        em.flush();
        return entity.toModel();
    }

    @Override
    @Transactional
    public long lockAndCountEnabledAdmins() {
        return em.createQuery(
                        "SELECT u FROM UserEntity u WHERE u.role = :role AND u.enabled = true", UserEntity.class)
                .setParameter("role", UserRole.ADMIN.name())
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList()
                .size();
    }

    @Override
    public boolean anyAdmin() {
        return !em.createQuery("SELECT u.id FROM UserEntity u WHERE u.role = :role", String.class)
                .setParameter("role", UserRole.ADMIN.name())
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
    }
}
