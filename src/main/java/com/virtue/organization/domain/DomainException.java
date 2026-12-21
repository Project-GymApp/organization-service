package com.virtue.organization.domain;

/**
 * An operation refused by a business rule. The API layer decides how each
 * reason is answered.
 *
 * <p>There is deliberately no "belongs to another tenant" reason: that must be
 * indistinguishable from not existing, so it raises {@link #notFound} like any
 * other miss.
 */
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
        SUBSCRIPTION_MISSING
    }

    private final Reason reason;
    private final String title;

    public DomainException(Reason reason, String title, String detail) {
        super(detail);
        this.reason = reason;
        this.title = title;
    }

    public static DomainException notFound(String what) {
        return new DomainException(Reason.NOT_FOUND, "Not found", what + " was not found.");
    }

    public static DomainException ruleViolated(String detail) {
        return new DomainException(Reason.RULE_VIOLATED, "Business rule violated", detail);
    }

    /** No gym is completed without an active subscription, by any route. */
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
}
