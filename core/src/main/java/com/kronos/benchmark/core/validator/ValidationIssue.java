package com.kronos.benchmark.core.validator;

/**
 * One finding about a configuration or message.
 *
 * @param location JSON Pointer to the field
 * @param hint     what to do about it, or null
 */
public record ValidationIssue(Severity severity, String location, String message, String hint) {

    public enum Severity {
        ERROR,
        /** Allowed, but probably not intended. */
        WARNING
    }

    public static ValidationIssue error(String location, String message, String hint) {
        return new ValidationIssue(Severity.ERROR, location, message, hint);
    }

    public static ValidationIssue warning(String location, String message, String hint) {
        return new ValidationIssue(Severity.WARNING, location, message, hint);
    }

    public boolean isError() {
        return severity == Severity.ERROR;
    }
}
