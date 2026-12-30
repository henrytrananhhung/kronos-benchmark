package com.kronos.benchmark.core.model.access;

/** What happened to one address. */
public enum AccessChangeKind {
    ADDED,
    ALREADY_PRESENT,
    REMOVED,
    NOT_PRESENT,
    /** Administrators are set in the deployment configuration, never here. */
    IS_ADMIN,
    /** The address has entry only through something Kronos does not change, such as a condition. */
    OUTSIDE_KRONOS,
    /** Not in {@code KRONOS_PARTICIPANT_DOMAINS}. */
    DOMAIN_NOT_ALLOWED,
    /** Google refused it; the reason says why. */
    REFUSED
}
