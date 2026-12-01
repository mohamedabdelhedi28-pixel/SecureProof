package tn.supcom.secureproof.iam.paseto;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.iam.model.UserRole;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * PASETO v4.public — Ed25519 signatures (Java 25 built-in).
 *
 * Token format: "v4.public." + base64url( payload_bytes || sig_64_bytes )
 * Signing input: PAE("v4.public.", payload, "", "") — binds header to payload.
 *
 * Key pair is generated at startup. TODO: migrate to Elytron Credential Store.
 */
@ApplicationScoped
public class PasetoV4Public {

    static final String HEADER = "v4.public.";
    private static final byte[] HEADER_BYTES = HEADER.getBytes(StandardCharsets.UTF_8);
    private static final byte[] EMPTY = new byte[0];
    private static final long TTL_SECONDS = 3600L;

    private PrivateKey privateKey;
    private PublicKey publicKey;

    @PostConstruct
    void init() {
        try {
            KeyPairGenerator gen = KeyPairGenerator.getInstance("Ed25519");
            KeyPair kp = gen.generateKeyPair();
            this.privateKey = kp.getPrivate();
            this.publicKey = kp.getPublic();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Ed25519 unavailable — JDK 15+ required", e);
        }
    }

    public String issue(TokenClaims claims) {
        try {
            byte[] payload = claims.toJson().getBytes(StandardCharsets.UTF_8);
            byte[] m2 = PreAuthEncoding.encode(HEADER_BYTES, payload, EMPTY, EMPTY);

            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(privateKey);
            signer.update(m2);
            byte[] sig = signer.sign();

            byte[] combined = new byte[payload.length + sig.length];
            System.arraycopy(payload, 0, combined, 0, payload.length);
            System.arraycopy(sig, 0, combined, payload.length, sig.length);

            return HEADER + Base64.getUrlEncoder().withoutPadding().encodeToString(combined);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Token signing failed", e);
        }
    }

    public Optional<TokenClaims> verify(String rawToken) {
        if (rawToken == null || !rawToken.startsWith(HEADER)) {
            return Optional.empty();
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(rawToken.substring(HEADER.length()));
            if (decoded.length < 64) return Optional.empty();

            byte[] payload = new byte[decoded.length - 64];
            byte[] sig = new byte[64];
            System.arraycopy(decoded, 0, payload, 0, payload.length);
            System.arraycopy(decoded, payload.length, sig, 0, 64);

            byte[] m2 = PreAuthEncoding.encode(HEADER_BYTES, payload, EMPTY, EMPTY);

            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(publicKey);
            verifier.update(m2);
            if (!verifier.verify(sig)) return Optional.empty();

            TokenClaims claims = TokenClaims.fromJson(new String(payload, StandardCharsets.UTF_8));
            if (Instant.now().getEpochSecond() > claims.expiresAt()) return Optional.empty();

            return Optional.of(claims);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public static TokenClaims newClaims(String userId, String email, UserRole role) {
        long now = Instant.now().getEpochSecond();
        return new TokenClaims(userId, email, role, now, now + TTL_SECONDS, UUID.randomUUID().toString());
    }
}
