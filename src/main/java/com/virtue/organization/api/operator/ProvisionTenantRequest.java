package com.virtue.organization.api.operator;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/**
 * What Virtue supplies to provision a gym.
 *
 * <p>The short code is chosen by whoever provisions rather than derived from the
 * gym's name: a derived code would collide as soon as two gyms share a name.
 */
public record ProvisionTenantRequest(
        @NotBlank String slug,
        @NotBlank String name,
        @Email String email,
        String phone,
        @NotBlank String currency,
        @NotBlank String timezone,
        @NotNull @PositiveOrZero BigDecimal enrollmentFee) {
}
