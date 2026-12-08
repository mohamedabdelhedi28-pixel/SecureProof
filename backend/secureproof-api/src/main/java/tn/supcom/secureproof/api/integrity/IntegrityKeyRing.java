package tn.supcom.secureproof.api.integrity;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.common.crypto.KeyLoader;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * HMAC-SHA-256 of the association "document / hidden identifier / hashes" (SEC-INT-02).
 *
 * Keys are VERSIONED so they can be rotated (every 90 days) without breaking the
 * verification of older documents: each document stores the version that sealed it.
 * <ul>
 *   <li>{@code secureproof.integrity.current-key-version} (default 1): version used for new documents;</li>
 *   <li>{@code secureproof.integrity.hmac-key.v1}, {@code .v2}, ... (32 bytes, base64): every
 *       version from 1 to the current one must stay configured.</li>
 * </ul>
 * Rotation: generate a new key ({@code openssl rand -base64 32}), add it as {@code .v<N+1>},
 * set the current version to N+1, restart. Never remove an old version while documents
 * sealed with it must remain verifiable.
 *
 * The keys must differ from the audit key ({@link ChainedAuditService#KEY_SETTING}): one key,
 * one purpose. The PDF worker never sees any of them.
 */
@ApplicationScoped
public class IntegrityKeyRing {

    public static final String CURRENT_VERSION_SETTING = "secureproof.integrity.current-key-version";
    public static final String KEY_SETTING_PREFIX = "secureproof.integrity.hmac-key.v";
    static final int KEY_BYTES = 32;
    private static final byte[] DOMAIN = "secureproof/document-association/v1".getBytes(StandardCharsets.US_ASCII);

    private int currentVersion;
    private Map<Integer, byte[]> keys;

    public IntegrityKeyRing() {
        // for CDI
    }

    /** For tests: explicit keys. */
    public IntegrityKeyRing(int currentVersion, Map<Integer, byte[]> keys) {
        init(currentVersion, keys);
    }

    @PostConstruct
    void init() {
        int current = Settings.getInt(CURRENT_VERSION_SETTING, 1);
        if (current < 1 || current > 1000) {
            throw new IllegalStateException("Setting '" + CURRENT_VERSION_SETTING + "' must be between 1 and 1000");
        }
        Map<Integer, byte[]> loaded = new TreeMap<>();
        for (int v = 1; v <= current; v++) {
            loaded.put(v, KeyLoader.load(KEY_SETTING_PREFIX + v, KEY_BYTES));
        }
        Optional<String> auditKey = Settings.get(ChainedAuditService.KEY_SETTING);
        if (auditKey.isPresent()) {
            byte[] audit = KeyLoader.load(ChainedAuditService.KEY_SETTING, KEY_BYTES);
            for (Map.Entry<Integer, byte[]> e : loaded.entrySet()) {
                if (MessageDigest.isEqual(audit, e.getValue())) {
                    throw new IllegalStateException("Integrity key v" + e.getKey()
                            + " must be different from the audit key (one key per purpose)");
                }
            }
        }
        init(current, loaded);
    }

    private void init(int current, Map<Integer, byte[]> source) {
        if (!source.containsKey(current)) throw new IllegalArgumentException("No key for the current version");
        Map<Integer, byte[]> copy = new TreeMap<>();
        source.forEach((v, k) -> {
            if (k == null || k.length != KEY_BYTES) throw new IllegalArgumentException("Integrity keys are 32 bytes");
            copy.put(v, k.clone());
        });
        this.currentVersion = current;
        this.keys = copy;
    }

    public int currentVersion() {
        return currentVersion;
    }

    /** The fields bound together. A change to any of them invalidates the seal. */
    public record Association(String documentId, String embeddedId, String originalSha256, String protectedSha256) {}

    public record Seal(int keyVersion, String hmacHex) {}

    public Seal seal(Association a) {
        return new Seal(currentVersion, HexFormat.of().formatHex(mac(keys.get(currentVersion), a)));
    }

    /** Constant-time check; false for an unknown key version or a malformed value. */
    public boolean verify(Association a, int keyVersion, String hmacHex) {
        byte[] key = keys.get(keyVersion);
        if (key == null || hmacHex == null || hmacHex.length() != 64) return false;
        byte[] expected;
        try {
            expected = HexFormat.of().parseHex(hmacHex);
        } catch (IllegalArgumentException e) {
            return false;
        }
        return MessageDigest.isEqual(mac(key, a), expected);
    }

    /** Length-prefixed fields: no two different associations give the same MAC input. */
    private static byte[] mac(byte[] key, Association a) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            update(mac, DOMAIN);
            for (String field : new String[]{a.documentId(), a.embeddedId(), a.originalSha256(), a.protectedSha256()}) {
                update(mac, Objects.requireNonNull(field, "association field").getBytes(StandardCharsets.UTF_8));
            }
            return mac.doFinal();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 unavailable", e);
        }
    }

    private static void update(Mac mac, byte[] bytes) {
        mac.update(ByteBuffer.allocate(4).putInt(bytes.length).array());
        mac.update(bytes);
    }

    @Override
    public String toString() {
        return "IntegrityKeyRing[current=v" + currentVersion + ", versions=" + keys.keySet() + "]"; // never the keys
    }
}
