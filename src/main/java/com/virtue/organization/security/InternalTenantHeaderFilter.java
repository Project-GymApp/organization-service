package com.virtue.organization.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Establishes the tenant for a service-token call that names it in
 * {@code X-Virtue-Tenant-Id} (C23, 009): the caller has no session to forward.
 *
 * <p>Not a bean, so Boot does not register it on every request: it runs only in
 * the chain that verified the service token. The header is required: answering
 * without it would mean answering across tenants.
 */
public class InternalTenantHeaderFilter extends OncePerRequestFilter {

    public static final String TENANT_HEADER = "X-Virtue-Tenant-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        UUID tenantId;
        try {
            tenantId = UUID.fromString(request.getHeader(TENANT_HEADER));
        } catch (IllegalArgumentException | NullPointerException e) {
            // Written directly: sendError re-enters the security chain and answers 401.
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.setContentType("application/problem+json");
            response.getWriter().write("{\"type\":\"https://virtue.app/errors/validation-failed\","
                    + "\"title\":\"Missing tenant\",\"status\":400,\"detail\":\"" + TENANT_HEADER
                    + " is required and must be a valid identifier.\"}");
            return;
        }
        TenantContext.set(tenantId);
        MDC.put("tenantId", tenantId.toString());
        try {
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove("tenantId");
        }
    }
}
