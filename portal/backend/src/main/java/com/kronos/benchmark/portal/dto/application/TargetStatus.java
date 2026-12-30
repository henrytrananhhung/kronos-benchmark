package com.kronos.benchmark.portal.dto.application;

/** Approval is needed only in a shared deployment, and only before a benchmark. */
public enum TargetStatus {
    NOT_NEEDED,
    /** The configuration has no usable address yet. */
    NO_ADDRESS,
    /** Not https on port 443, so nobody can approve it. */
    NOT_ALLOWED,
    WAITING,
    APPROVED
}
