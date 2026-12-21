package com.virtue.organization.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates the operator surface: an operator's token from the console, or the
 * server's own credential. One at a time: a request carrying both is refused.
 *
 * <p>A gym's session is refused outright, whatever permissions it carries: the
 * decoder takes nothing but an operator's token.
 */
public class OperatorAuthenticationFilter extends OncePerRequestFilter {

    /** Anyone acting for Virtue. */
    static final String OPERATOR = "OPERATOR";
    /** The server's credential alone, for what the console never does. */
    static final String SERVER = "SERVER";

    private static final String OPERATOR_HEADER = "X-Operator-Credential";
    private static final String BEARER = "Bearer ";

    private final byte[] expected;
    private final JwtDecoder operatorTokens;

    public OperatorAuthenticationFilter(String credential, JwtDecoder operatorTokens) {
        this.expected = credential == null ? new byte[0] : credential.getBytes(StandardCharsets.UTF_8);
        this.operatorTokens = operatorTokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        Authentication operator = authenticate(request);
        if (operator == null) {
            // setStatus, not sendError: an error dispatch re-enters the security
            // chain and is denied there as 403, hiding the real reason.
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(operator);
        try {
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Authentication authenticate(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        String credential = request.getHeader(OPERATOR_HEADER);
        if ((authorization == null) == (credential == null)) {
            return null;
        }
        if (credential != null) {
            return isServer(credential) ? as("server", OPERATOR, SERVER) : null;
        }
        if (!authorization.startsWith(BEARER)) {
            return null;
        }
        try {
            String id = operatorTokens.decode(authorization.substring(BEARER.length())).getSubject();
            return as(UUID.fromString(id), OPERATOR);
        } catch (JwtException e) {
            return null;
        }
    }

    private static Authentication as(Object who, String... roles) {
        return new UsernamePasswordAuthenticationToken(who, null,
                AuthorityUtils.createAuthorityList(
                        Arrays.stream(roles).map("ROLE_"::concat).toList()));
    }

    /** Constant-time: a timing difference leaks the credential a character at a time. */
    private boolean isServer(String presented) {
        return expected.length > 0
                && MessageDigest.isEqual(expected, presented.getBytes(StandardCharsets.UTF_8));
    }
}
