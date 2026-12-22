package com.virtue.organization.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.OptionalLong;
import org.springframework.web.filter.OncePerRequestFilter;

class PublicReadLimitFilter extends OncePerRequestFilter {

    private final SourceAddress address;
    private final SourceLimit limit;

    PublicReadLimitFilter(SourceAddress address, int readsPerHour) {
        this.address = address;
        this.limit = new SourceLimit(readsPerHour, System::currentTimeMillis);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        OptionalLong wait = "GET".equals(request.getMethod())
                ? limit.retryAfterSeconds(address.of(request)) : OptionalLong.empty();
        if (wait.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(wait.getAsLong()));
        response.setContentType("application/problem+json");
        response.getWriter().write("{\"type\":\"https://virtue.app/errors/rate-limited\","
                + "\"title\":\"Too many requests\",\"status\":429,\"detail\":\"Try again later.\"}");
    }
}
