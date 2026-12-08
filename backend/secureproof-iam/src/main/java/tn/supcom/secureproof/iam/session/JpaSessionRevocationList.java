package tn.supcom.secureproof.iam.session;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;

import java.time.Instant;

@ApplicationScoped
public class JpaSessionRevocationList implements SessionRevocationList {

    /** jti are server-generated UUIDs; anything longer is not one of our tokens. */
    private static final int MAX_JTI_LENGTH = 64;

    @PersistenceContext
    EntityManager em;

    public JpaSessionRevocationList() {
        // for CDI
    }

    /** For tests outside the container. */
    public JpaSessionRevocationList(EntityManager em) {
        this.em = em;
    }

    @Override
    @Transactional
    public void revoke(String jti, long expiresAtEpochSeconds) {
        if (jti == null || jti.length() > MAX_JTI_LENGTH) return;
        em.createQuery("DELETE FROM RevokedSessionEntity r WHERE r.expiresAt <= :now")
                .setParameter("now", Instant.now().getEpochSecond())
                .executeUpdate();
        if (em.find(RevokedSessionEntity.class, jti) == null) {
            em.persist(new RevokedSessionEntity(jti, expiresAtEpochSeconds));
        }
    }

    @Override
    public boolean isRevoked(String jti) {
        if (jti == null || jti.length() > MAX_JTI_LENGTH) return false;
        return em.find(RevokedSessionEntity.class, jti) != null;
    }
}
