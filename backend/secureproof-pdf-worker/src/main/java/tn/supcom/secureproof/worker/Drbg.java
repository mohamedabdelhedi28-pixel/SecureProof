package tn.supcom.secureproof.worker;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Deterministic keyed generator: SHA-256(seed || counter) blocks. Same seed, same sequence,
 * on every JVM and version (unlike java.util.Random, whose 48-bit state could be brute-forced
 * from a marked image). Used for marking positions, signs and dithers — not for secrets.
 */
final class Drbg {

    private final MessageDigest sha;
    private final byte[] seed;
    private final byte[] block = new byte[32];
    private long counter;
    private int pos = 32;

    Drbg(byte[] seed, String purpose) {
        try {
            sha = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        sha.update(purpose.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        sha.update((byte) 0);
        sha.update(seed);
        this.seed = sha.digest(); // domain-separated seed
    }

    private int nextByte() {
        if (pos == 32) {
            sha.update(seed);
            for (int i = 7; i >= 0; i--) sha.update((byte) (counter >>> (8 * i)));
            counter++;
            try {
                sha.digest(block, 0, 32);
            } catch (java.security.DigestException e) {
                throw new IllegalStateException(e);
            }
            pos = 0;
        }
        return block[pos++] & 0xff;
    }

    long nextLong() {
        long v = 0;
        for (int i = 0; i < 8; i++) v = (v << 8) | nextByte();
        return v;
    }

    boolean nextBoolean() {
        return (nextByte() & 1) == 1;
    }

    /** Uniform in [0, 1). */
    double nextDouble() {
        return (nextLong() >>> 11) * 0x1.0p-53;
    }

    /** Uniform in [0, bound), without modulo bias. */
    int nextInt(int bound) {
        long limit = Long.MAX_VALUE - (Long.MAX_VALUE % bound);
        long v;
        do {
            v = nextLong() >>> 1;
        } while (v >= limit);
        return (int) (v % bound);
    }
}
