package tn.supcom.secureproof.api.storage;

import tn.supcom.secureproof.api.integrity.IntegrityKeyRing;
import tn.supcom.secureproof.audit.ChainedAuditService;
import tn.supcom.secureproof.common.config.Settings;
import tn.supcom.secureproof.common.crypto.KeyLoader;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * AES-256-GCM encryption of the stored files (SEC-DATA-03).
 *
 * File layout: "SPE1" | key version (4 bytes) | nonce (12 random bytes) | ciphertext | tag.
 * The header and the storage key are authenticated (AAD): a modified file, or a file
 * renamed to take the place of another one, is refused.
 *
 * Keys are versioned like the integrity keys: {@code secureproof.storage.aes-key.v1}, ...
 * (32 bytes, base64) and {@code secureproof.storage.current-key-version} (default 1).
 * They must differ from the HMAC keys.
 */
final class StorageCipher {

    static final String CURRENT_VERSION_SETTING = "secureproof.storage.current-key-version";
    static final String KEY_SETTING_PREFIX = "secureproof.storage.aes-key.v";
    private static final byte[] MAGIC = "SPE1".getBytes(StandardCharsets.US_ASCII);
    private static final int HEADER = 8;
    private static final int NONCE = 12;
    private static final int TAG_BITS = 128;

    private final SecureRandom random = new SecureRandom();
    private final int currentVersion;
    private final Map<Integer, byte[]> keys = new TreeMap<>();

    StorageCipher(int currentVersion, Map<Integer, byte[]> source) {
        if (!source.containsKey(currentVersion)) throw new IllegalArgumentException("No key for the current version");
        source.forEach((version, key) -> {
            if (key.length != 32) throw new IllegalArgumentException("Storage keys are 32 bytes");
            keys.put(version, key.clone());
        });
        this.currentVersion = currentVersion;
    }

    static StorageCipher fromSettings() {
        int current = Settings.getInt(CURRENT_VERSION_SETTING, 1);
        if (current < 1 || current > 1000) {
            throw new IllegalStateException("Setting '" + CURRENT_VERSION_SETTING + "' must be between 1 and 1000");
        }
        Map<Integer, byte[]> loaded = new TreeMap<>();
        for (int v = 1; v <= current; v++) {
            byte[] key = KeyLoader.load(KEY_SETTING_PREFIX + v, 32);
            requireDistinct(key, ChainedAuditService.KEY_SETTING);
            requireDistinct(key, IntegrityKeyRing.KEY_SETTING_PREFIX + 1);
            loaded.put(v, key);
        }
        return new StorageCipher(current, loaded);
    }

    private static void requireDistinct(byte[] key, String otherSetting) {
        if (Settings.get(otherSetting).isPresent()
                && MessageDigest.isEqual(key, KeyLoader.load(otherSetting, 32))) {
            throw new IllegalStateException("The storage key must be different from '" + otherSetting + "'");
        }
    }

    static boolean isEncrypted(byte[] file) {
        return file.length >= HEADER && Arrays.equals(file, 0, MAGIC.length, MAGIC, 0, MAGIC.length);
    }

    byte[] encrypt(String storageKey, byte[] plain) {
        byte[] header = ByteBuffer.allocate(HEADER).put(MAGIC).putInt(currentVersion).array();
        byte[] nonce = new byte[NONCE];
        random.nextBytes(nonce);
        try {
            Cipher c = cipher(Cipher.ENCRYPT_MODE, keys.get(currentVersion), nonce, header, storageKey);
            byte[] sealed = c.doFinal(plain);
            return ByteBuffer.allocate(HEADER + NONCE + sealed.length).put(header).put(nonce).put(sealed).array();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    byte[] decrypt(String storageKey, byte[] file) {
        if (!isEncrypted(file) || file.length < HEADER + NONCE + TAG_BITS / 8) {
            throw new StorageIntegrityException("Stored file is not an encrypted document", null);
        }
        byte[] key = keys.get(ByteBuffer.wrap(file, MAGIC.length, 4).getInt());
        if (key == null) throw new StorageIntegrityException("Stored file uses an unknown key version", null);
        try {
            Cipher c = cipher(Cipher.DECRYPT_MODE, key, Arrays.copyOfRange(file, HEADER, HEADER + NONCE),
                    Arrays.copyOf(file, HEADER), storageKey);
            return c.doFinal(file, HEADER + NONCE, file.length - HEADER - NONCE);
        } catch (GeneralSecurityException e) {
            throw new StorageIntegrityException("Stored file failed authentication", e);
        }
    }

    private static Cipher cipher(int mode, byte[] key, byte[] nonce, byte[] header, String storageKey)
            throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
        c.updateAAD(header);
        c.updateAAD(storageKey.getBytes(StandardCharsets.US_ASCII));
        return c;
    }
}
