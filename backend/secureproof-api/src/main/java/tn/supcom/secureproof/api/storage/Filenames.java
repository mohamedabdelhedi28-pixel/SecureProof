package tn.supcom.secureproof.api.storage;

import java.text.Normalizer;

/**
 * Cleans the display name a user gives to an uploaded document.
 * The result is metadata only (shown in lists, used in Content-Disposition later);
 * it is never used to build a file-system path.
 */
public final class Filenames {

    public static final String DEFAULT = "document.pdf";
    private static final int MAX_LENGTH = 200;

    private Filenames() {}

    public static String sanitize(String raw) {
        if (raw == null) return DEFAULT;
        String name = Normalizer.normalize(raw, Normalizer.Form.NFC);
        // Keep only the last path segment: "../../etc/passwd" -> "passwd", "C:\\x\\a.pdf" -> "a.pdf"
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        name = name.substring(slash + 1);
        // Control characters, characters forbidden on common file systems, quotes (header injection)
        name = name.replaceAll("[\\p{Cntrl}<>:\"|?*;]", "_").strip();
        while (name.startsWith(".")) name = name.substring(1);
        if (name.length() > MAX_LENGTH) name = name.substring(0, MAX_LENGTH);
        return name.isBlank() ? DEFAULT : name;
    }
}
