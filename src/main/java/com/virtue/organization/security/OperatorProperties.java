package com.virtue.organization.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The operator surface (clarification C1).
 *
 * @param port deliberately distinct from the application's, so "not publicly
 *     exposed" is enforceable by infrastructure rather than by configuration
 * @param credential the whole of operator authentication: C1 forbids inventing
 *     operator identities, roles or user management
 */
@ConfigurationProperties(prefix = "virtue.operator")
public record OperatorProperties(int port, String credential) {
}
