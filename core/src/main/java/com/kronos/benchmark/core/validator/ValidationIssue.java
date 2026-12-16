package com.kronos.benchmark.core.validator;

/**
 * One finding about a configuration or message.
 *
 * @param location JSON Pointer to the field
 * @param hint     what to do about it, or null
 * @param missing  JSON Pointer to a required part that is not there yet, or null when something is there but wrong
 */
public record ValidationIssue(Severity severity, String location, String message, String hint, String missing) {

    public enum Severity {
        ERROR,
        /** Allowed, but probably not intended. */
        WARNING
    }

    public static ValidationIssue error(String location, String message, String hint) {
        return new ValidationIssue(Severity.ERROR, location, message, hint, null);
    }

    /** A required part that is not there yet. Work that only has such findings is unfinished, not wrong. */
    static ValidationIssue missing(String location, String message, String missing) {
        return new ValidationIssue(Severity.ERROR, location, message, null, missing);
    }

    public static ValidationIssue warning(String location, String message, String hint) {
        return new ValidationIssue(Severity.WARNING, location, message, hint, null);
    }

    public boolean isError() {
        return severity == Severity.ERROR;
    }
}
