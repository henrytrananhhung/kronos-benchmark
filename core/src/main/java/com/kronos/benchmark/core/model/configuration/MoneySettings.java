package com.kronos.benchmark.core.model.configuration;

/** Currency and unit of every amount in the configuration and in the seed messages. */
public record MoneySettings(String currency, int decimals, Unit unit) {

    public enum Unit {
        MAJOR,
        MINOR
    }
}
