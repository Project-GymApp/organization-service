package com.virtue.organization.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Token verification and operator-surface settings.
 *
 * @param jwt how to verify tokens; Auth issues them, this service only verifies
 * @param operator the separate operator surface (clarification C1)
 */
@ConfigurationProperties(prefix = "virtue")
public record SecurityProperties(Jwt jwt, Operator operator) {

    /**
     * @param publicKey PEM public key, for before Auth exists
     * @param jwksUri Auth's key set; takes precedence once set (004)
     */
    public record Jwt(String publicKey, String jwksUri, String issuer) {
    }

    /**
     * @param port a port distinct from the application's, so "not publicly
     *     exposed" is enforceable by infrastructure rather than configuration
     * @param credential the whole of operator authentication: clarification C1
     *     forbids inventing operator identities
     */
    public record Operator(int port, String credential) {
    }
}
