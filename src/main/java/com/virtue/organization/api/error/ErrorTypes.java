package com.virtue.organization.api.error;

import java.net.URI;

public final class ErrorTypes {

    private static final String BASE = "https://virtue.app/errors/";

    public static final URI VALIDATION_FAILED = URI.create(BASE + "validation-failed");
    public static final URI NOT_FOUND = URI.create(BASE + "not-found");
    public static final URI PAGE_NOT_FOUND = URI.create(BASE + "page-not-found");
    public static final URI METHOD_NOT_ALLOWED = URI.create(BASE + "method-not-allowed");
    public static final URI CONFLICT = URI.create(BASE + "conflict");
    public static final URI SLUG_TAKEN = URI.create(BASE + "slug-taken");
    public static final URI BRANCH_NAME_TAKEN = URI.create(BASE + "branch-name-taken");
    public static final URI ALREADY_SUSPENDED = URI.create(BASE + "already-suspended");
    public static final URI NOT_SUSPENDABLE = URI.create(BASE + "not-suspendable");
    public static final URI NOT_SUSPENDED = URI.create(BASE + "not-suspended");
    public static final URI RULE_VIOLATED = URI.create(BASE + "rule-violated");
    public static final URI SUBSCRIPTION_MISSING = URI.create(BASE + "subscription-missing");
    public static final URI FORBIDDEN = URI.create(BASE + "forbidden");
    public static final URI NO_TENANT_CONTEXT = URI.create(BASE + "no-tenant-context");
    public static final URI DEPENDENCY_UNAVAILABLE = URI.create(BASE + "dependency-unavailable");

    private ErrorTypes() {
    }
}
