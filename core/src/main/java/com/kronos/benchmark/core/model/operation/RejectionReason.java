package com.kronos.benchmark.core.model.operation;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Business reasons for a refusal. */
@Getter
@RequiredArgsConstructor
public enum RejectionReason {
    SPACE_TAKEN(true),
    ALREADY_HAS_SPACE(true),
    INSUFFICIENT_BALANCE(false),
    BOOKING_CLOSED(false),
    OTHER(false);

    /** Whether the benchmark provokes this refusal on purpose. Users are funded and booking is open, so others are not. */
    private final boolean expected;
}
