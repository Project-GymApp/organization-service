package com.virtue.organization.api.branch;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.UUID;

public final class BranchRequests {

    public record Open(
            @NotBlank String name,
            String address,
            String city,
            @Email String email,
            String phone,
            @PositiveOrZero Integer capacity) {
    }

    public record Update(
            String name,
            String address,
            String city,
            @Email String email,
            String phone,
            @PositiveOrZero Integer capacity) {
    }

    public record AssignManager(@NotNull UUID staffId) {
    }

    private BranchRequests() {
    }
}
