package tn.supcom.secureproof.iam.session;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.util.OptionalLong;

@ApplicationScoped
public class JpaLoginLockStore implements LoginLockStore {

    @PersistenceContext
    EntityManager em;

    public JpaLoginLockStore() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaLoginLockStore(EntityManager em) {
        this.em = em;
    }

    @Override
    public OptionalLong lockedUntil(String keyHash) {
        LoginLockEntity lock = em.find(LoginLockEntity.class, keyHash);
        return lock == null ? OptionalLong.empty() : OptionalLong.of(lock.lockedUntil());
    }

    @Override
    @Transactional
    public void lock(String keyHash, long untilEpochMs) {
        // Expired locks are useless: purge them so the table cannot grow without bound.
        em.createQuery("DELETE FROM LoginLockEntity l WHERE l.lockedUntil < :now")
                .setParameter("now", System.currentTimeMillis())
                .executeUpdate();
        LoginLockEntity existing = em.find(LoginLockEntity.class, keyHash);
        if (existing == null) {
            em.persist(new LoginLockEntity(keyHash, untilEpochMs));
        } else {
            existing.extendTo(untilEpochMs);
        }
    }

    @Override
    @Transactional
    public void unlock(String keyHash) {
        LoginLockEntity existing = em.find(LoginLockEntity.class, keyHash);
        if (existing != null) em.remove(existing);
    }
}
