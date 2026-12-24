package com.kronos.benchmark.portal.access.model;

/** How far the portal may trust the snapshot of the participants. */
public enum Freshness {
    FRESH, STALE, OLD, MISSING;

    /** Whether participants are admitted by it. */
    public boolean admitsParticipants() {
        return this == FRESH || this == STALE;
    }
}
