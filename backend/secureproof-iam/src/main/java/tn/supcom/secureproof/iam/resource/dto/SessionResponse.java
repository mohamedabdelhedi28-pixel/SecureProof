package tn.supcom.secureproof.iam.resource.dto;

import tn.supcom.secureproof.iam.model.UserAccount;

/**
 * Returned by login and /auth/me. The session token itself is only in the HttpOnly
 * cookie; the frontend keeps csrfToken in memory and sends it as X-CSRF-Token.
 */
public record SessionResponse(UserDto user, String csrfToken) {

    public static SessionResponse of(UserAccount account, String csrfToken) {
        return new SessionResponse(UserDto.of(account), csrfToken);
    }
}
