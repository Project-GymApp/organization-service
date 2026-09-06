package com.virtue.organization.security;

/**
 * The permission codes this service enforces.
 *
 * <p>Codes are platform-defined vocabulary (001 FR-227); roles that group them
 * are defined per tenant by Auth. This service only checks them.
 */
public final class Permissions {

    public static final String TENANT_READ = "tenant.read";
    public static final String TENANT_UPDATE = "tenant.update";
    public static final String BRANCHES_READ = "branches.read";
    public static final String BRANCHES_CREATE = "branches.create";
    public static final String BRANCHES_UPDATE = "branches.update";
    public static final String CONFIGURATION_READ = "configuration.read";
    public static final String CONFIGURATION_UPDATE = "configuration.update";

    private Permissions() {
    }
}
