package tn.supcom.secureproof.common.crypto;

import tn.supcom.secureproof.common.config.Settings;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

/**
 * Loads fixed-length secret keys (base64) from {@link Settings}.
 *
 * - Configured value: must decode to exactly {@code expectedLength} bytes.
 * - Missing value in prod mode: startup fails (no silent fallback).
 * - Missing value in dev mode: an ephemeral random key is generated and a warning logged.
 *   Tokens and audit HMACs created with it become unverifiable after a restart.
 *
 * Generate a key: {@code openssl rand -base64 32}
 */
public final class KeyLoader {

    private static final System.Logger LOG = System.getLogger(KeyLoader.class.getName());
    private static final SecureRandom RNG = new SecureRandom();

    private KeyLoader() {}

    public static byte[] load(String settingKey, int expectedLength) {
        Optional<String> configured = Settings.get(settingKey);
        if (configured.isPresent()) {
            return decode(settingKey, configured.get(), expectedLength);
        }
        if (Settings.isDevMode()) {
            LOG.log(System.Logger.Level.WARNING,
                    "Secret ''{0}'' is not configured: using an EPHEMERAL random key (dev mode only).",
                    settingKey);
            byte[] key = new byte[expectedLength];
            RNG.nextBytes(key);
            return key;
        }
        throw new IllegalStateException("Missing required secret '" + settingKey
                + "' (system property or environment variable " + Settings.toEnvName(settingKey) + ")");
    }

    static byte[] decode(String settingKey, String base64, int expectedLength) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            // Never echo the value itself: it is a secret.
            throw new IllegalStateException("Secret '" + settingKey + "' is not valid base64");
        }
        if (key.length != expectedLength) {
            throw new IllegalStateException("Secret '" + settingKey + "' must decode to "
                    + expectedLength + " bytes (got " + key.length + ")");
        }
        return key;
    }
}
