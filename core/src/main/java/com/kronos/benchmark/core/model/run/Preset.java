package com.kronos.benchmark.core.model.run;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Locale;

/** Which benchmark to run. All presets except TRIAL are fixed. */
public enum Preset {
    @JsonProperty("trial")
    TRIAL,
    @JsonProperty("race")
    RACE,
    @JsonProperty("sustained")
    SUSTAINED,
    @JsonProperty("full")
    FULL;

    /** The preset with its name from the files, for example "trial". */
    public static Preset of(String name) {
        return valueOf(name.toUpperCase(Locale.ROOT));
    }

    public boolean isOfficial() {
        return this != TRIAL;
    }
}
