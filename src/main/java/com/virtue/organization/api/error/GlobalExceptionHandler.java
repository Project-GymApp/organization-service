package com.virtue.organization.api.error;

import com.virtue.organization.config.CorrelationId;
import com.virtue.organization.domain.DomainException;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ProblemDetail handle(ApiException e, HttpServletRequest request) {
        return problem(e.status(), e.title(), e.getMessage(), e.type().toString(), request);
    }

    @ExceptionHandler(DomainException.class)
    public ProblemDetail handle(DomainException e, HttpServletRequest request) {
        HttpStatus status = switch (e.reason()) {
            case INVALID -> HttpStatus.BAD_REQUEST;
            case NOT_FOUND, PAGE_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case SLUG_TAKEN, BRANCH_NAME_TAKEN, ALREADY_SUSPENDED, NOT_SUSPENDABLE, NOT_SUSPENDED ->
                    HttpStatus.CONFLICT;
            case RULE_VIOLATED, SUBSCRIPTION_MISSING -> HttpStatus.UNPROCESSABLE_ENTITY;
        };
        URI type = switch (e.reason()) {
            case INVALID -> ErrorTypes.VALIDATION_FAILED;
            case NOT_FOUND -> ErrorTypes.NOT_FOUND;
            case PAGE_NOT_FOUND -> ErrorTypes.PAGE_NOT_FOUND;
            case SLUG_TAKEN -> ErrorTypes.SLUG_TAKEN;
            case BRANCH_NAME_TAKEN -> ErrorTypes.BRANCH_NAME_TAKEN;
            case ALREADY_SUSPENDED -> ErrorTypes.ALREADY_SUSPENDED;
            case NOT_SUSPENDABLE -> ErrorTypes.NOT_SUSPENDABLE;
            case NOT_SUSPENDED -> ErrorTypes.NOT_SUSPENDED;
            case RULE_VIOLATED -> ErrorTypes.RULE_VIOLATED;
            case SUBSCRIPTION_MISSING -> ErrorTypes.SUBSCRIPTION_MISSING;
        };
        ProblemDetail problem = problem(status, e.title(), e.getMessage(), type.toString(), request);
        if (e.field() != null) {
            problem.setProperty("errors", List.of(e.field() + ": " + e.getMessage()));
        }
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handle(MethodArgumentNotValidException e, HttpServletRequest request) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "Validation failed",
                "One or more fields are invalid.", ErrorTypes.VALIDATION_FAILED.toString(), request);
        List<String> errors = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .toList();
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handle(HttpMessageNotReadableException e, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "Validation failed",
                "The body is missing or is not valid.", ErrorTypes.VALIDATION_FAILED.toString(), request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handle(AccessDeniedException e, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "Forbidden",
                "You do not have permission to perform this operation.",
                ErrorTypes.FORBIDDEN.toString(), request);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handle(NoResourceFoundException e, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "Not found",
                "No operation is served at this path.", ErrorTypes.NOT_FOUND.toString(), request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ProblemDetail> handle(HttpRequestMethodNotSupportedException e,
            HttpServletRequest request) {
        ProblemDetail problem = problem(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed",
                "This path does not accept " + e.getMethod() + ".",
                ErrorTypes.METHOD_NOT_ALLOWED.toString(), request);
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .headers(e.getHeaders())
                .body(problem);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handle(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "Validation failed",
                "'" + e.getName() + "' is not in a valid format.",
                ErrorTypes.VALIDATION_FAILED.toString(), request);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ProblemDetail handle(IllegalStateException e, HttpServletRequest request) {
        log.warn("Rejected request without resolvable tenant context: {}", request.getRequestURI());
        return problem(HttpStatus.UNAUTHORIZED, "No tenant context",
                "The request carried no resolvable tenant context.",
                ErrorTypes.NO_TENANT_CONTEXT.toString(), request);
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception e, HttpServletRequest request) {
        log.error("Unhandled failure on {}", request.getRequestURI(), e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "Internal error",
                "The request could not be completed.", null, request);
    }

    private ProblemDetail problem(HttpStatus status, String title, String detail,
            String type, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        problem.setTitle(title);
        problem.setDetail(detail);
        if (type != null) {
            problem.setType(java.net.URI.create(type));
        }
        problem.setInstance(java.net.URI.create(request.getRequestURI()));
        problem.setProperty("correlationId", CorrelationId.current());
        return problem;
    }
}
