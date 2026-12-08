package tn.supcom.secureproof.iam.session;

import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token ids (jti) invalidated before their natural expiry: logout, renewal.
 * Entries are dropped once the token would have expired anyway.
 *
 * TODO (phase 2): move to the database so revocation survives a restart / is shared
 * between nodes.
 */
@ApplicationScoped
public class SessionRevocationList {

    private final ConcurrentHashMap<String, Long> revoked = new ConcurrentHashMap<>();

    public void revoke(String jti, long expiresAtEpochSeconds) {
        purgeExpired();
        revoked.put(jti, expiresAtEpochSeconds);
    }

    public boolean isRevoked(String jti) {
        return revoked.containsKey(jti);
    }

    private void purgeExpired() {
        long now = Instant.now().getEpochSecond();
        revoked.entrySet().removeIf(e -> e.getValue() <= now);
    }
}
