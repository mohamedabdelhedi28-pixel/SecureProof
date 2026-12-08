package tn.supcom.secureproof.iam.paseto;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import tn.supcom.secureproof.common.crypto.KeyLoader;
import tn.supcom.secureproof.iam.model.UserRole;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * PASETO v4.public — Ed25519 signatures (Java 25 built-in).
 *
 * Token format: "v4.public." + base64url( payload_bytes || sig_64_bytes )
 * Signing input: PAE("v4.public.", payload, "", "") — binds header to payload.
 *
 * The 32-byte Ed25519 seed comes from {@code secureproof.paseto.seed} (base64), so sessions
 * survive a restart and the key never lives in the repository (I-03).
 */
@ApplicationScoped
public class PasetoV4Public {

    public static final String SEED_SETTING = "secureproof.paseto.seed";
    /** Session lifetime; renewed while the user is active (see SessionRenewalFilter). */
    public static final long TTL_SECONDS = 30 * 60L;

    static final String HEADER = "v4.public.";
    private static final byte[] HEADER_BYTES = HEADER.getBytes(StandardCharsets.UTF_8);
    private static final byte[] EMPTY = new byte[0];
    // DER prefixes for raw Ed25519 keys (RFC 8410)
    private static final byte[] PKCS8_PREFIX = HexFormat.of().parseHex("302e020100300506032b657004220420");
    private static final byte[] X509_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");
    private static final SecureRandom RNG = new SecureRandom();

    private PrivateKey privateKey;
    private PublicKey publicKey;

    @PostConstruct
    void init() {
        init(KeyLoader.load(SEED_SETTING, 32));
    }

    void init(byte[] seed) {
        try {
            byte[] publicRaw = new Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().getEncoded();
            KeyFactory kf = KeyFactory.getInstance("Ed25519");
            this.privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(concat(PKCS8_PREFIX, seed)));
            this.publicKey = kf.generatePublic(new X509EncodedKeySpec(concat(X509_PREFIX, publicRaw)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Ed25519 key setup failed", e);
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

            return HEADER + Base64.getUrlEncoder().withoutPadding().encodeToString(concat(payload, sig));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Token signing failed", e);
        }
    }

    public Optional<TokenClaims> verify(String rawToken) {
        if (rawToken == null || !rawToken.startsWith(HEADER) || rawToken.length() > 4096) {
            return Optional.empty();
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(rawToken.substring(HEADER.length()));
            if (decoded.length <= 64) return Optional.empty();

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
            long now = Instant.now().getEpochSecond();
            if (now >= claims.exp() || claims.iat() > now + 60) return Optional.empty();

            return Optional.of(claims);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** Claims for a fresh login: new CSRF token, auth_time = now. */
    public static TokenClaims newClaims(String userId, String email, UserRole role) {
        long now = Instant.now().getEpochSecond();
        return new TokenClaims(userId, email, role, now, now + TTL_SECONDS,
                UUID.randomUUID().toString(), randomToken(), now);
    }

    /** Claims for a renewed session: same CSRF token and auth_time, new id and expiry. */
    public static TokenClaims renewedClaims(TokenClaims old, UserRole currentRole) {
        long now = Instant.now().getEpochSecond();
        return new TokenClaims(old.sub(), old.email(), currentRole, now, now + TTL_SECONDS,
                UUID.randomUUID().toString(), old.csrf(), old.authTime());
    }

    static String randomToken() {
        byte[] b = new byte[32];
        RNG.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
