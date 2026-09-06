package com.virtue.organization.api.error;

import java.net.URI;
import org.springframework.http.HttpStatus;

/**
 * A failure that maps to a specific problem-details response.
 *
 * <p>Note there is no distinct "belongs to another tenant" exception. Such a
 * request must be indistinguishable from the record not existing (spec FR-044),
 * so it raises {@link #notFound} like any other miss. Row-level security means
 * the code usually cannot tell the difference either, which is the point.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final URI type;
    private final String title;

    public ApiException(HttpStatus status, URI type, String title, String detail) {
        super(detail);
        this.status = status;
        this.type = type;
        this.title = title;
    }

    public static ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorTypes.NOT_FOUND, "Not found",
                what + " was not found.");
    }

    public static ApiException conflict(URI type, String title, String detail) {
        return new ApiException(HttpStatus.CONFLICT, type, title, detail);
    }

    public static ApiException ruleViolated(String detail) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, ErrorTypes.RULE_VIOLATED,
                "Business rule violated", detail);
    }

    public static ApiException dependencyUnavailable(String detail) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, ErrorTypes.DEPENDENCY_UNAVAILABLE,
                "Dependency unavailable", detail);
    }

    public HttpStatus status() {
        return status;
    }

    public URI type() {
        return type;
    }

    public String title() {
        return title;
    }
}
