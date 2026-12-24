package com.kronos.benchmark.mock.parking.model;

import java.time.LocalDate;

public record Reservation(String reservationId, Account account, int spaceId, LocalDate date) {

    public boolean belongsTo(Batch batch) {
        return account.batch() == batch;
    }
}
