package tn.supcom.secureproof.iam.resource.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tn.supcom.secureproof.iam.model.UserRole;

/** Password policy: 12 to 128 characters (length matters more than composition rules). */
public record CreateUserRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull @Size(min = 12, max = 128) String password,
        @NotNull UserRole role
) {
    @Override
    public String toString() {
        return "CreateUserRequest[email=" + email + ", role=" + role + ", password=***]";
    }
}
