package tn.supcom.secureproof.api.storage;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import tn.supcom.secureproof.common.config.Settings;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Optional;
import java.util.UUID;

/**
 * Private PDF storage (I-02, SEC-DATA-02, SEC-DOC-08).
 *
 * - Lives outside any web-served directory; files are only reachable through the API,
 *   after authorization.
 * - File names are random UUIDs generated here. A user-supplied file name is metadata
 *   only and is never used to build a path (no path traversal possible).
 * - Every resolved path is re-checked to be inside the storage root.
 * - On POSIX systems, files are created with mode 600.
 *
 * Location: {@code secureproof.storage.dir}, otherwise {@code ${jboss.server.data.dir}/secureproof/documents}
 * on WildFly, otherwise (dev mode only) a temporary directory.
 * - Files are encrypted with AES-256-GCM ({@link StorageCipher}, SEC-DATA-03).
 *
 * Files written before encryption existed are refused, unless
 * {@code secureproof.storage.accept-plaintext=true} (transition only).
 */
@ApplicationScoped
public class PdfStorage {

    public static final String DIR_SETTING = "secureproof.storage.dir";
    private static final String EXT = ".pdf";

    static final String ACCEPT_PLAINTEXT_SETTING = "secureproof.storage.accept-plaintext";

    private Path root;
    private StorageCipher cipher;
    private boolean acceptPlaintext;

    public PdfStorage() {
        // for CDI
    }

    /** For tests: storage rooted in the given directory, with a random key. */
    public PdfStorage(Path rootDir) {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        this.cipher = new StorageCipher(1, java.util.Map.of(1, key));
        init(rootDir);
    }

    PdfStorage(Path rootDir, StorageCipher cipher, boolean acceptPlaintext) {
        this.cipher = cipher;
        this.acceptPlaintext = acceptPlaintext;
        init(rootDir);
    }

    @PostConstruct
    void init() {
        cipher = StorageCipher.fromSettings();
        acceptPlaintext = Boolean.parseBoolean(Settings.getOrDefault(ACCEPT_PLAINTEXT_SETTING, "false"));
        init(resolveRoot());
    }

    void init(Path rootDir) {
        try {
            this.root = Files.createDirectories(rootDir).toRealPath();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot create PDF storage directory", e);
        }
    }

    private static Path resolveRoot() {
        Optional<String> configured = Settings.get(DIR_SETTING);
        if (configured.isPresent()) return Path.of(configured.get());
        String jbossData = System.getProperty("jboss.server.data.dir");
        if (jbossData != null) return Path.of(jbossData, "secureproof", "documents");
        if (Settings.isDevMode()) return Path.of(System.getProperty("java.io.tmpdir"), "secureproof-documents");
        throw new IllegalStateException("Missing setting " + DIR_SETTING);
    }

    /** Stores the bytes under a new random key and returns that key. */
    public String store(byte[] content) {
        String key = UUID.randomUUID().toString();
        Path target = pathFor(key);
        try {
            Files.write(target, cipher.encrypt(key, content), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            restrictPermissions(target);
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot store document", e);
        }
    }

    public byte[] read(String key) {
        try {
            byte[] file = Files.readAllBytes(pathFor(key));
            if (acceptPlaintext && !StorageCipher.isEncrypted(file)) return file;
            return cipher.decrypt(UUID.fromString(key).toString(), file);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read document", e);
        }
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(pathFor(key));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot delete document", e);
        }
    }

    Path pathFor(String key) {
        String safeKey;
        try {
            safeKey = UUID.fromString(key).toString();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        Path p = root.resolve(safeKey + EXT).normalize();
        if (!p.startsWith(root)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return p;
    }

    private static void restrictPermissions(Path p) throws IOException {
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rw-------"));
        }
    }
}
