package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.BookingWindow;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.stereotype.Component;

/** Knows which day a user can book. Ordinary users wait for the daily opening; a benchmark batch is open at once. */
@Component
public class BookingCalendar {

    private final MockProperties properties;
    private final Clock clock;

    public BookingCalendar(MockProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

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
