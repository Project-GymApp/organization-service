package com.virtue.organization.domain;

public class DomainException extends RuntimeException {

    public enum Reason {
        INVALID,
        NOT_FOUND,
        SLUG_TAKEN,
        BRANCH_NAME_TAKEN,
        RULE_VIOLATED,
        ALREADY_SUSPENDED,
        NOT_SUSPENDABLE,
        NOT_SUSPENDED,
        SUBSCRIPTION_MISSING,
        PAGE_NOT_FOUND
    }

    private final Reason reason;
    private final String title;
    private final String field;

    public DomainException(Reason reason, String title, String detail) {
        this(reason, title, detail, null);
    }

    private DomainException(Reason reason, String title, String detail, String field) {
        super(detail);
        this.reason = reason;
        this.title = title;
        this.field = field;
    }

    public static DomainException invalid(String field, String detail) {
        return new DomainException(Reason.INVALID, "Validation failed", detail, field);
    }

    public static DomainException pageNotFound() {
        return new DomainException(Reason.PAGE_NOT_FOUND, "Page not found", "There is no page at this address.");
    }

    public static DomainException notFound(String what) {
        return new DomainException(Reason.NOT_FOUND, "Not found", what + " was not found.");
    }

    public static DomainException ruleViolated(String detail) {
        return new DomainException(Reason.RULE_VIOLATED, "Business rule violated", detail);
    }

    public static DomainException subscriptionMissing() {
        return new DomainException(Reason.SUBSCRIPTION_MISSING, "Subscription missing",
                "The gym has no active subscription.");
    }

    public Reason reason() {
        return reason;
    }

    public String title() {
        return title;
    }

    public String field() {
        return field;
    }
}
