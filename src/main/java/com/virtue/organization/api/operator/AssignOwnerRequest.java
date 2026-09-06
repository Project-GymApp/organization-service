package com.virtue.organization.api.operator;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Nominates the staff member who owns the gym. */
public record AssignOwnerRequest(@NotNull UUID staffId) {
}
