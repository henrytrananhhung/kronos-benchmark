package com.kronos.benchmark.portal.application.model;

/**
 * What a person may do with an application and with all its runs, past and future (decision 106). Ordered from the
 * fewest to the most rights.
 */
public enum ApplicationRole {
    /** Reads the application's summary, all its runs and their full reports. Starts nothing. */
    VIEWER,
    /** Like a viewer, and starts runs; stops and cleans up only the runs this person started. */
    RUNNER,
    /** Created the application: changes it, its key, its monitoring and its sharing, and controls all its runs. */
    OWNER,
    /** Administers this Kronos: everything the owner may, for every application. Never granted on an application. */
    ADMIN;

    public boolean atLeast(ApplicationRole other) {
        return compareTo(other) >= 0;
    }

    /** Whether an owner may give this role to somebody else. */
    public boolean isGrantable() {
        return this == VIEWER || this == RUNNER;
    }

    public static ApplicationRole higher(ApplicationRole one, ApplicationRole other) {
        return one == null ? other : other == null ? one : one.atLeast(other) ? one : other;
    }
}
