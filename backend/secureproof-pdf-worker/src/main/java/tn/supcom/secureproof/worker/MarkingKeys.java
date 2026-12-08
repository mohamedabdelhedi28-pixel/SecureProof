package tn.supcom.secureproof.worker;

import java.util.HexFormat;

/**
 * Per-distribution marking parameters, derived by WildFly from its HMAC key (the key itself
 * never reaches the worker).
 *
 * @param wmSeed seed of the spread-spectrum watermark pattern (32 bytes)
 * @param fpSeed seed of the fingerprint positions and dithers (32 bytes)
 * @param fingerprint the 64-bit fingerprint (random, contains no personal data)
 */
record MarkingKeys(byte[] wmSeed, byte[] fpSeed, long fingerprint) {

    static MarkingKeys parse(String wmHex, String fpHex, String idHex) {
        if (!wmHex.matches("[0-9a-f]{64}") || !fpHex.matches("[0-9a-f]{64}") || !idHex.matches("[0-9a-f]{16}")) {
            throw new IllegalArgumentException("invalid marking parameters");
        }
        return new MarkingKeys(HexFormat.of().parseHex(wmHex), HexFormat.of().parseHex(fpHex),
                Long.parseUnsignedLong(idHex, 16));
    }
}
