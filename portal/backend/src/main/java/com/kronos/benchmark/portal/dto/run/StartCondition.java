package com.kronos.benchmark.portal.dto.run;

import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * One thing that Kronos looks at before a benchmark starts, for the page that offers the start.
 *
 * @param title   the kind in words
 * @param details what is wrong or worth knowing, in sentences. Empty when there is nothing to say
 * @param who     who can change it, or null when nobody has to do anything
 */
public record StartCondition(Kind kind, String title, State state, List<String> details, Who who) {

    /** In the order in which the page shows them. The page knows for each one where it can be changed. */
    @Getter
    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    public enum Kind {
        ROLE("Your role on this application"),
        CONFIGURATION("Configuration of the application"),
        PRICE("Currency of the price"),
        KEY("Management key"),
        TARGET("Address of the application"),
        HOSTING("Where the application runs"),
        PROJECT("Google Cloud project"),
        CLOUD_RUN("Cloud Run monitoring"),
        CLOUD_SQL("Cloud SQL monitoring"),
        ACCESS_CHECK("Access check"),
        CONFIRMATION("Confirmation of the resources"),
        MONITOR("Monitor of Kronos"),
        REDIS("Memorystore for Redis monitoring"),
        TEST_DATA("Test data of earlier benchmarks"),
        RUN_LIMIT("Benchmarks per day"),
        KRONOS("Kronos");

        private final String title;
    }

    public enum State {
        READY,
        /** Something has to be entered or done. */
        MISSING,
        /** Something is there, but it cannot be used. */
        INVALID,
        /** Somebody else, or Kronos itself, has to finish something. */
        WAITING,
        /** Worth knowing. The benchmark can start. */
        WARNING,
        /** Not set up, and not needed. */
        OPTIONAL;

        public boolean blocks() {
            return this == MISSING || this == INVALID || this == WAITING;
        }
    }

    public enum Who {
        YOU,
        OWNER,
        ADMINISTRATOR
    }

    public StartCondition {
        details = List.copyOf(details);
    }

    public StartCondition(Kind kind, State state, List<String> details, Who who) {
        this(kind, kind.title(), state, details, who);
    }

    public static StartCondition ready(Kind kind) {
        return new StartCondition(kind, State.READY, List.of(), null);
    }
}
