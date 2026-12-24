package com.kronos.benchmark.mock.parking.model;

/** When the business APIs decide. */
public enum Processing {
    /** Every answer is final. */
    SYNCHRONOUS,
    /** Reservations and deposits are accepted with 202 and decided later. */
    ASYNCHRONOUS,
    /** Deposits and refusals that are certain at once are final. Other reservations are accepted and decided later. */
    HYBRID
}
