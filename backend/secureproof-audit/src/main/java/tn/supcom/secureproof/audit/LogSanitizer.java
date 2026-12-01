package tn.supcom.secureproof.audit;

import java.util.regex.Pattern;

/**
 * Neutralises two log-injection attack classes:
 *  1. CRLF injection — carriage-return / newline characters that forge extra log lines.
 *  2. Sensitive-value leakage — passwords, tokens, keys logged in plain text.
 */
public final class LogSanitizer {

    // \r\n must be matched as a unit before \r and \n individually
    private static final Pattern CRLF = Pattern.compile("\\r\\n|\\r|\\n");

    // key=value or key: value sensitive pairs
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?i)(password|passwd|pwd|token|secret|key|credential)\\s*[=:]\\s*\\S+");

    // Bearer <token> in HTTP Authorization headers (space-separated)
    private static final Pattern BEARER = Pattern.compile("(?i)bearer\\s+\\S+");

    private LogSanitizer() {}

    public static String sanitize(String input) {
        if (input == null) return "";
        String noBearer = BEARER.matcher(input).replaceAll("bearer=[REDACTED]");
        String noSensitive = SENSITIVE.matcher(noBearer).replaceAll(m -> m.group(1) + "=[REDACTED]");
        return CRLF.matcher(noSensitive).replaceAll("[CRLF]");
    }
}
