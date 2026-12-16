package com.kronos.benchmark.worker.model;

import com.fasterxml.jackson.annotation.JsonProperty;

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

    public boolean isOfficial() {
        return this != TRIAL;
    }
}
