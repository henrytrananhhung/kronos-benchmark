package com.kronos.benchmark.mock.parking.service;

import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.model.BookingWindow;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Knows which day a user can book. Ordinary users wait for the daily opening; a benchmark batch is open at once. */
@Component
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class BookingCalendar {

    private final ParkingProperties properties;
    private final Clock clock;

    public BookingWindow windowFor(Account account) {
        return account.batch() == null ? ordinaryWindow() : account.batch().window();
    }

    public BookingWindow openNow() {
        return new BookingWindow(today().plusDays(1), clock.instant());
    }

    public Instant now() {
        return clock.instant();
    }

    private BookingWindow ordinaryWindow() {
        LocalDate today = today();
        Instant opensAt = today.atTime(properties.openingTime()).atZone(properties.zone()).toInstant();
        return new BookingWindow(today.plusDays(1), opensAt);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(properties.zone()));
    }
}
