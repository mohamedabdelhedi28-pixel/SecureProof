package tn.supcom.secureproof.common.config;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Single entry point for runtime configuration.
 *
 * Lookup order for a key such as {@code secureproof.audit.hmac-key}:
 *  1. JVM system property {@code secureproof.audit.hmac-key}
 *     (WildFly: {@code /system-property=secureproof.audit.hmac-key:add(value=...)},
 *     which can itself reference an Elytron credential store expression);
 *  2. environment variable {@code SECUREPROOF_AUDIT_HMAC_KEY}.
 *
 * Secrets are never read from files inside the repository (I-03 / SEC-DATA-04).
 *
 * {@code secureproof.mode} defaults to {@code prod}: missing secrets then make the
 * application refuse to start (fail closed). Only {@code dev} allows ephemeral keys.
 */
public final class Settings {

    public static final String MODE = "secureproof.mode";

    private Settings() {}

    public static Optional<String> get(String key) {
        String value = System.getProperty(key);
        if (value == null || value.isBlank()) {
            value = System.getenv(toEnvName(key));
        }
        return (value == null || value.isBlank()) ? Optional.empty() : Optional.of(value.trim());
    }

    public static String getOrDefault(String key, String defaultValue) {
        return get(key).orElse(defaultValue);
    }

    public static int getInt(String key, int defaultValue) {
        return get(key).map(v -> {
            try {
                return Integer.parseInt(v);
            } catch (NumberFormatException e) {
                throw new IllegalStateException("Setting '" + key + "' must be an integer");
            }
        }).orElse(defaultValue);
    }

    public static List<String> getList(String key, List<String> defaultValue) {
        return get(key)
                .map(v -> Arrays.stream(v.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList())
                .orElse(defaultValue);
    }

    public static boolean isDevMode() {
        return get(MODE).map(m -> m.equalsIgnoreCase("dev")).orElse(false);
    }

    public static String toEnvName(String key) {
        return key.toUpperCase(Locale.ROOT).replace('.', '_').replace('-', '_');
    }
}
