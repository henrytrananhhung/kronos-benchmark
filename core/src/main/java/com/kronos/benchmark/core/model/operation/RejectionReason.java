package com.kronos.benchmark.core.model.operation;

/** Business reasons for a refusal. */
public enum RejectionReason {
    SPACE_TAKEN(true),
    ALREADY_HAS_SPACE(true),
    INSUFFICIENT_BALANCE(false),
    BOOKING_CLOSED(false),
    OTHER(false);

    private final boolean expected;

    RejectionReason(boolean expected) {
        this.expected = expected;
    }

    /** Whether the benchmark provokes this refusal on purpose. Users are funded and booking is open, so others are not. */
    public boolean expected() {
        return expected;
    }
}
