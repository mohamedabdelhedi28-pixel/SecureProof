package tn.supcom.secureproof.iam.resource.dto;

import jakarta.validation.constraints.NotNull;
import tn.supcom.secureproof.iam.model.UserRole;

public record ChangeRoleRequest(@NotNull UserRole role) {}
