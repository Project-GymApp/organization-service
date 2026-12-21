package com.virtue.organization.security;

import java.util.Optional;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Who acts for Virtue on the operator port, as {@link OperatorAuthenticationFilter}
 * established it. Empty when it is done from the server with its credential.
 */
public final class CurrentOperator {

    private CurrentOperator() {
    }

    public static Optional<UUID> id() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof UUID id
                ? Optional.of(id) : Optional.empty();
    }
}
