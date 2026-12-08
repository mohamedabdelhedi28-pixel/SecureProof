package tn.supcom.secureproof.iam.resource.dto;

import jakarta.validation.constraints.NotNull;

public record ChangeStatusRequest(@NotNull Boolean enabled) {}
