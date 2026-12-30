package com.kronos.benchmark.mock.model;

/** A stored deposit with the current balance of the wallet. */
public record DepositReceipt(Deposit deposit, long balanceMinor) {
}
