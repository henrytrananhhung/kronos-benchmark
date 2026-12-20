package com.kronos.benchmark.portal.exception;

import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;
import org.springframework.http.HttpStatus;

/** A request that cannot be fulfilled, with the answer for the browser. */
public class PortalException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<ValidationIssue> issues;

    private PortalException(HttpStatus status, String code, String message, List<ValidationIssue> issues) {
        super(message);
        this.status = status;
        this.code = code;
        this.issues = List.copyOf(issues);
    }

    public static PortalException notFound(String what) {
        return new PortalException(HttpStatus.NOT_FOUND, "NOT_FOUND", what + " does not exist", List.of());
    }

    public static PortalException conflict(String code, String message) {
        return new PortalException(HttpStatus.CONFLICT, code, message, List.of());
    }

    /** For something that the person can see but not change. What nobody may see is not found. */
    public static PortalException forbidden(String message) {
        return new PortalException(HttpStatus.FORBIDDEN, "FORBIDDEN", message, List.of());
    }

    /** Somebody else has changed it since it was read. */
    public static PortalException outdated(String message) {
        return new PortalException(HttpStatus.PRECONDITION_FAILED, "CHANGED_ELSEWHERE", message, List.of());
    }

    /** The request does not say which revision it changes. */
    public static PortalException revisionRequired() {
        return new PortalException(HttpStatus.PRECONDITION_REQUIRED, "REVISION_REQUIRED",
                "Say which revision you change with If-Match, or that the application is new with If-None-Match: *",
                List.of());
    }

    public static PortalException invalid(String code, String message) {
        return new PortalException(HttpStatus.UNPROCESSABLE_CONTENT, code, message, List.of());
    }

    /** Refused for a while, for example during an update. Trying again later can succeed. */
    public static PortalException unavailable(String code, String message) {
        return new PortalException(HttpStatus.SERVICE_UNAVAILABLE, code, message, List.of());
    }

    public static PortalException invalidConfiguration(String message, List<ValidationIssue> issues) {
        return new PortalException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_CONFIGURATION", message, issues);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public List<ValidationIssue> issues() {
        return issues;
    }
}
