package com.virtue.organization.api.operator;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record AssignOwnerRequest(@NotNull UUID staffId) {
}
