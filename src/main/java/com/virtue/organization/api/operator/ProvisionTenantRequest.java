package com.virtue.organization.api.operator;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

public record ProvisionTenantRequest(
        @NotBlank String slug,
        @NotBlank String name,
        @Email String email,
        String phone,
        @NotBlank String currency,
        @NotBlank String timezone,
        @NotNull @PositiveOrZero BigDecimal enrollmentFee) {
}
