package com.kronos.benchmark.mock.parking.model;

/** A charge as the audit reports it, with the account that paid. */
public record ChargeFacts(Account account, Charge charge) {
}
