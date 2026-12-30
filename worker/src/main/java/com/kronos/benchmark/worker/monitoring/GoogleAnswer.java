package com.kronos.benchmark.worker.monitoring;

import tools.jackson.databind.JsonNode;

/**
 * The answer to a call whose refusals the caller handles itself, such as a change of a policy.
 *
 * @param body Google's answer, also for a refusal; an empty object when it was no JSON
 */
public record GoogleAnswer(int status, JsonNode body) {

    public boolean ok() {
        return status == 200;
    }

    /** Google's own words for a refusal, shortened, for administrators only: they may name accounts. */
    public String message() {
        String text = body.path("error").path("message").asString("");
        String shown = text.isBlank() ? "HTTP " + status : text;
        return shown.length() > 300 ? shown.substring(0, 300) + " …" : shown;
    }
}
