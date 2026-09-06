package com.virtue.organization.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Establishes the tenant for the request from the verified token's {@code tenant}
 * claim, and from nowhere else.
 *
 * <p>Never from a path, query, header or body value: those are caller-controlled
 * and forgeable (spec FR-042). A token without a usable tenant claim leaves the
 * context unset, so downstream work either refuses outright or reads nothing —
 * never everything (spec FR-043).
 */
@Component
public class TenantAuthenticationFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
            Jwt jwt = jwtAuthentication.getToken();
            String tenantClaim = jwt.getClaimAsString(TokenClaims.TENANT);
            if (tenantClaim != null && !tenantClaim.isBlank()) {
                try {
                    UUID tenantId = UUID.fromString(tenantClaim);
                    TenantContext.set(tenantId);
                    MDC.put("tenantId", tenantId.toString());
                } catch (IllegalArgumentException e) {
                    // A malformed claim is treated as no claim: refuse rather
                    // than guess which tenant was meant.
                    TenantContext.clear();
                }
            }
        }
        chain.doFilter(request, response);
    }
}
