package com.kronos.benchmark.core.model.operation;

/** The three business operations of a parking application that Kronos measures. */
public enum OperationType {
    RESERVE("reserve"),
    SPACES("spaces"),
    DEPOSIT("deposit");

    private final String configurationKey;

    OperationType(String configurationKey) {
        this.configurationKey = configurationKey;
    }

    /** Name of the operation in the participant configuration. */
    public String configurationKey() {
        return configurationKey;
    }
}
