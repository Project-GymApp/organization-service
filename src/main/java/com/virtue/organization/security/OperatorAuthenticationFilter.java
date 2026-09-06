package com.virtue.organization.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates the operator surface with a static credential.
 *
 * <p>Clarification C1 forbids a platform-operator account model, so this is the
 * whole of it: no operator identities, roles or user management.
 *
 * <p>A staff session token is rejected outright, whatever permissions it carries
 * (spec FR-052). Provisioning must be unreachable from the path staff use, and a
 * gym owner's token must never come close to it.
 */
public class OperatorAuthenticationFilter extends OncePerRequestFilter {

    private static final String OPERATOR_HEADER = "X-Operator-Credential";
    private final byte[] expected;

    public OperatorAuthenticationFilter(String credential) {
        this.expected = credential == null ? new byte[0] : credential.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        if (request.getHeader("Authorization") != null) {
            // A staff token, on the operator port. Refuse without looking at it.
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        String presented = request.getHeader(OPERATOR_HEADER);
        if (presented == null || expected.length == 0
                || !MessageDigest.isEqual(expected, presented.getBytes(StandardCharsets.UTF_8))) {
            // Constant-time comparison: a timing difference would leak the
            // credential a character at a time.
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("operator", null,
                        List.of(new SimpleGrantedAuthority("ROLE_OPERATOR"))));
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
