package com.virtue.organization.security;

/** Claim names in the access token Auth issues. */
public final class TokenClaims {

    public static final String TENANT = "tenant";
    public static final String STAFF = "staff";
    public static final String PERMISSIONS = "perms";
    /** A client session's subject (013); never alongside {@code staff}. */
    public static final String CLIENT = "client";

    private TokenClaims() {
    }
}
