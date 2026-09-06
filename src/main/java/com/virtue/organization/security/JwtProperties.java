package com.virtue.organization.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How this service verifies tokens. It never issues them.
 *
 * @param publicKey a PEM-less base64 RSA public key, used before Auth exists
 * @param jwksUri Auth's key set; takes precedence once set, which is the whole
 *     of the change needed when Auth ships in feature 004
 */
@ConfigurationProperties(prefix = "virtue.security.jwt")
public record JwtProperties(String publicKey, String jwksUri, String issuer) {
}
