package tn.supcom.secureproof.iam.crypto;

import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Argon2id password hashing (OWASP minimum: m=12288, t=3, p=1).
 * Salt is embedded in the stored string as base64(salt) + "$" + base64(hash).
 */
public final class Argon2idHasher {

    private static final int MEMORY_KB = 12_288;
    private static final int ITERATIONS = 3;
    private static final int PARALLELISM = 1;
    private static final int SALT_LEN = 32;
    private static final int HASH_LEN = 32;
    private static final SecureRandom RNG = new SecureRandom();

    private Argon2idHasher() {}

    public static String hash(char[] password) {
        byte[] salt = new byte[SALT_LEN];
        RNG.nextBytes(salt);
        byte[] hash = compute(password, salt);
        Base64.Encoder enc = Base64.getEncoder();
        return enc.encodeToString(salt) + "$" + enc.encodeToString(hash);
    }

    /** Returns false (never throws) on a malformed stored value. */
    public static boolean verify(char[] password, String stored) {
        if (password == null || stored == null) return false;
        String[] parts = stored.split("\\$", 2);
        if (parts.length != 2) return false;
        try {
            byte[] salt = Base64.getDecoder().decode(parts[0]);
            byte[] expected = Base64.getDecoder().decode(parts[1]);
            if (salt.length != SALT_LEN || expected.length != HASH_LEN) return false;
            return MessageDigest.isEqual(expected, compute(password, salt));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] compute(char[] password, byte[] salt) {
        Argon2Parameters params = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withIterations(ITERATIONS)
                .withMemoryAsKB(MEMORY_KB)
                .withParallelism(PARALLELISM)
                .withSalt(salt)
                .build();
        byte[] hash = new byte[HASH_LEN];
        Argon2BytesGenerator gen = new Argon2BytesGenerator();
        gen.init(params);
        gen.generateBytes(password, hash, 0, hash.length);
        return hash;
    }
}
