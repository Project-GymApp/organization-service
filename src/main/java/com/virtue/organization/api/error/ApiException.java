package com.virtue.organization.api.error;

import java.net.URI;
import org.springframework.http.HttpStatus;

/** A failure outside the business rules: bad input at the edge, or a peer that did not answer. */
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
