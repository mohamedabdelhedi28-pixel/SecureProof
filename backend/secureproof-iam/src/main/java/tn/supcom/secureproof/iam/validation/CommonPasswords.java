package tn.supcom.secureproof.iam.validation;

import java.util.Locale;
import java.util.Set;

/**
 * Refusal of well-known passwords that satisfy the length rule (SEC-AUTH-04).
 *
 * A short built-in list, not a breach corpus: it catches the usual way of reaching 12
 * characters (a common word followed or surrounded by digits and symbols, keyboard walks,
 * one repeated character).
 */
public final class CommonPasswords {

    private static final Set<String> EXACT = Set.of(
            "123456789012", "1234567890123", "123123123123", "012345678910", "111222333444",
            "qwertyuiop12", "qwertyuiop123", "azertyuiop12", "azertyuiop123", "1q2w3e4r5t6y",
            "qazwsxedcrfv", "q1w2e3r4t5y6", "abc123abc123", "abcdefghijkl");

    /** Compared with the letters of the password only. */
    private static final Set<String> WORDS = Set.of(
            "password", "passwordpassword", "motdepasse", "passw", "admin", "administrator",
            "administrateur", "welcome", "bienvenue", "letmein", "iloveyou", "qwerty", "qwertyuiop",
            "azerty", "azertyuiop", "changeme", "secret", "secureproof", "supcom", "football",
            "sunshine", "princess", "monkey", "dragon", "soleil", "doudou", "loulou", "tunisie");

    private CommonPasswords() {}

    public static boolean contains(String password) {
        String p = password.toLowerCase(Locale.ROOT);
        if (p.isEmpty() || EXACT.contains(p) || p.chars().distinct().count() == 1) return true;
        return WORDS.contains(p.replaceAll("[^\\p{L}]", ""));
    }
}
