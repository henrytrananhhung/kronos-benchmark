package com.kronos.benchmark.mock.parking.model;

import java.time.Instant;
import java.time.LocalDate;

/** Which day can be booked, and from when. */
public record BookingWindow(LocalDate date, Instant opensAt) {

    public boolean isOpen(Instant now) {
        return !now.isBefore(opensAt);
    }
}
