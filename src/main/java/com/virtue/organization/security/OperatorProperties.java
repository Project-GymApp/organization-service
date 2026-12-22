package com.virtue.organization.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "virtue.operator")
public record OperatorProperties(int port, String credential) {
}
