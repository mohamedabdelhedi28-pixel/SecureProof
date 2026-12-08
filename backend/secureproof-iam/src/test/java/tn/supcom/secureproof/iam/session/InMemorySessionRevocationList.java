package tn.supcom.secureproof.iam.session;

import java.util.concurrent.ConcurrentHashMap;

/** Test double of {@link SessionRevocationList}. */
public class InMemorySessionRevocationList implements SessionRevocationList {

    private final ConcurrentHashMap<String, Long> revoked = new ConcurrentHashMap<>();

    @Override
    public void revoke(String jti, long expiresAtEpochSeconds) {
        revoked.put(jti, expiresAtEpochSeconds);
    }

    @Override
    public boolean isRevoked(String jti) {
        return jti != null && revoked.containsKey(jti);
    }
}
