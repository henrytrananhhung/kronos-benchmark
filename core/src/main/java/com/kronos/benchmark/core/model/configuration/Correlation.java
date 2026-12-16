package com.kronos.benchmark.core.model.configuration;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Where to find the ID that links a request with the audit. */
public record Correlation(Source from, String path, String name) {

    public enum Source {
        @JsonProperty("request")
        REQUEST,
        @JsonProperty("response.body")
        RESPONSE_BODY,
        @JsonProperty("response.header")
        RESPONSE_HEADER
    }
}
