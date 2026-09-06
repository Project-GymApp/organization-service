package com.virtue.organization.config;

import com.virtue.organization.security.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Establishes a correlation id for every request and puts it, plus the tenant, on
 * the logging context.
 *
 * <p>Takes the id from an inbound {@code traceparent} where present so a single
 * business operation stays traceable across services, and generates one
 * otherwise. Personal data is deliberately never added here: telemetry carries
 * the tenant, never the person (001 FR-262).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        String correlationId = resolve(request);
        MDC.put(CorrelationId.MDC_KEY, correlationId);
        response.setHeader(CorrelationId.HEADER, correlationId);
        try {
            chain.doFilter(request, response);
        } finally {
            // Tenant is added by the security filter once the token is verified;
            // both are cleared here so a pooled thread carries nothing forward.
            MDC.remove(CorrelationId.MDC_KEY);
            MDC.remove("tenantId");
            TenantContext.clear();
        }
    }

    private String resolve(HttpServletRequest request) {
        String traceparent = request.getHeader(CorrelationId.TRACEPARENT);
        if (traceparent != null && !traceparent.isBlank()) {
            // W3C format: version-traceid-spanid-flags. The trace id identifies
            // the operation across every service it touches.
            String[] parts = traceparent.split("-");
            if (parts.length >= 2 && !parts[1].isBlank()) {
                return parts[1];
            }
        }
        String header = request.getHeader(CorrelationId.HEADER);
        if (header != null && !header.isBlank()) {
            return header;
        }
        return UUID.randomUUID().toString();
    }
}
