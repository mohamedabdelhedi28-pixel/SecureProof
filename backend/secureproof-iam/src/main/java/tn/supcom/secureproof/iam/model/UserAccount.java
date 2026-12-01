package tn.supcom.secureproof.iam.model;

public record UserAccount(
        String id,
        String email,
        String hashedPassword,
        UserRole role
) {}
