package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Whether the test data is gone, and how we know.
 *
 * @param retained true when the data was kept on purpose, until the user asks for its cleanup. Never true together with
 *                 confirmed. Missing in results written before decision 100
 */
public record CleanupResult(
        boolean confirmed, String detail, @JsonInclude(JsonInclude.Include.NON_DEFAULT) Boolean retained) {

    public CleanupResult {
        retained = Boolean.TRUE.equals(retained);
    }

    public CleanupResult(boolean confirmed, String detail) {
        this(confirmed, detail, false);
    }

    /** The test data of the last execution, kept for investigation. */
    public static CleanupResult kept() {
        return new CleanupResult(false,
                "The test data is kept for investigation until you ask Kronos to clean it up", true);
    }
}
