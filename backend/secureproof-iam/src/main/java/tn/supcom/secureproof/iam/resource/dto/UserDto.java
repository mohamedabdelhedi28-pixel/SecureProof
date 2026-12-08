package tn.supcom.secureproof.iam.resource.dto;

import tn.supcom.secureproof.iam.model.UserAccount;

/** Public view of an account: never contains the password hash. */
public record UserDto(String id, String email, String role, boolean enabled, String createdAt) {

    public static UserDto of(UserAccount a) {
        return new UserDto(a.id(), a.email(), a.role().name(), a.enabled(), a.createdAt().toString());
    }
}
