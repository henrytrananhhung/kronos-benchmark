package com.kronos.benchmark.worker.result;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * How confirmed operations were linked to stored facts.
 *
 * @param byId      the ID from the answer or request is in the audit: exact
 * @param byRequest only one operation fits: inferred
 * @param ambiguous several operations fit, so only the totals of the group were checked
 * @param missing   nothing fits
 */
public record Matching(
        @JsonProperty("BY_ID") long byId,
        @JsonProperty("BY_REQUEST") long byRequest,
        @JsonProperty("AMBIGUOUS") long ambiguous,
        @JsonProperty("MISSING") long missing) {

    /** Both kinds of operations that change money. */
    public record Summary(Matching reservations, Matching deposits) {
    }
}
