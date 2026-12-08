package tn.supcom.secureproof.api.engine;

import java.util.HexFormat;

/**
 * Per-distribution marking parameters sent to the worker through the job's params file (never
 * on the command line, which other local users can read). The seeds are derived from the
 * integrity key; the key itself never leaves WildFly.
 *
 * @param wmSeed      32-byte seed of the watermark pattern
 * @param fpSeed      32-byte seed of the fingerprint positions and dithers
 * @param fingerprint 64 random bits (no personal data)
 */
public record MarkingKeys(byte[] wmSeed, byte[] fpSeed, long fingerprint) {

    public static final int SEED_BYTES = 32;

    public MarkingKeys {
        if (wmSeed == null || fpSeed == null || wmSeed.length != SEED_BYTES || fpSeed.length != SEED_BYTES) {
            throw new IllegalArgumentException("Marking seeds must be " + SEED_BYTES + " bytes");
        }
        wmSeed = wmSeed.clone();
        fpSeed = fpSeed.clone();
    }

    @Override
    public byte[] wmSeed() {
        return wmSeed.clone();
    }

    @Override
    public byte[] fpSeed() {
        return fpSeed.clone();
    }

    /** 16 lowercase hex digits, as stored in {@code distributions.fingerprint_id}. */
    public String fingerprintHex() {
        return hex(fingerprint);
    }

    public static String hex(long fingerprint) {
        return HexFormat.of().toHexDigits(fingerprint);
    }

    public static long parseFingerprint(String hex) {
        if (hex == null || !hex.matches("[0-9a-f]{16}")) throw new IllegalArgumentException("Invalid fingerprint id");
        return Long.parseUnsignedLong(hex, 16);
    }

    /** {@code wm:fp:id} as expected by the worker. */
    String encode() {
        HexFormat h = HexFormat.of();
        return h.formatHex(wmSeed) + ":" + h.formatHex(fpSeed) + ":" + fingerprintHex();
    }

    @Override
    public String toString() {
        return "MarkingKeys[fingerprint=" + fingerprintHex() + "]"; // never print the seeds
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof MarkingKeys k && k.fingerprint == fingerprint
                && java.security.MessageDigest.isEqual(k.wmSeed, wmSeed) && java.security.MessageDigest.isEqual(k.fpSeed, fpSeed);
    }

    @Override
    public int hashCode() {
        return Long.hashCode(fingerprint);
    }
}
