package tn.supcom.secureproof.iam.session;

import jakarta.ws.rs.core.NewCookie;

/**
 * Session cookie (S-02, SEC-AUTH-05): the PASETO token never reaches JavaScript.
 *
 * - {@code __Host-} prefix: the browser only accepts it with Secure, Path=/ and no Domain,
 *   so a sibling sub-domain cannot overwrite it.
 * - HttpOnly: unreadable from JavaScript (an XSS cannot steal it).
 * - SameSite=Strict: not sent on cross-site requests (first CSRF barrier; the
 *   X-CSRF-Token header is the second one).
 */
public final class SessionCookies {

    public static final String NAME = "__Host-sp_session";

    private SessionCookies() {}

    public static NewCookie session(String token, long maxAgeSeconds) {
        return base().value(token).maxAge((int) maxAgeSeconds).build();
    }

    public static NewCookie cleared() {
        return base().value("").maxAge(0).build();
    }

    private static NewCookie.Builder base() {
        return new NewCookie.Builder(NAME)
                .path("/")
                .secure(true)
                .httpOnly(true)
                .sameSite(NewCookie.SameSite.STRICT);
    }
}
