package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Locale;

/** Which benchmark to run. */
public enum Preset {
    /** The fixed integration trial. */
    @JsonProperty("trial")
    TRIAL,
    /** Official: 1,000 users race for 80 spaces. */
    @JsonProperty("race")
    RACE,
    /** Official: 1,500 operations per second for 180 s, one or more executions. */
    @JsonProperty("sustained")
    SUSTAINED,
    /** Official: the race, then the sustained executions. */
    @JsonProperty("full")
    FULL,
    /** Chosen freely within the limits of the runner. Never official, also when it matches an official preset. */
    @JsonProperty("custom")
    CUSTOM;

    /** What a run is for, and how its result may be used. */
    public enum Category {
        TRIAL,
        OFFICIAL,
        CUSTOM
    }

    /** The preset with its name from the files, for example "trial". */
    public static Preset of(String name) {
        return valueOf(name.toUpperCase(Locale.ROOT));
    }

    public Category category() {
        return switch (this) {
            case TRIAL -> Category.TRIAL;
            case RACE, SUSTAINED, FULL -> Category.OFFICIAL;
            case CUSTOM -> Category.CUSTOM;
        };
    }

    public boolean isOfficial() {
        return category() == Category.OFFICIAL;
    }

    /** Whether the preset contains official sustained executions. */
    public boolean hasOfficialSustained() {
        return this == SUSTAINED || this == FULL;
    }
}
