package com.kronos.benchmark.portal.integration.dto;

import com.kronos.benchmark.core.validator.ValidationIssue;
import java.util.List;
import java.util.Map;

/**
 * What Kronos would make of a configuration and a seed answer. JSON parts are text, because a browser would round
 * large numbers. Login data and keys are replaced.
 *
 * @param management seed, audit and cleanup requests
 * @param normalized what the mapping makes of the sample answer
 * @param operations business requests by their name in the configuration
 * @param wellFormed whether the structure is right: no finding of the JSON Schema. Findings about the meaning are checked
 *                   only for the parts whose structure is right
 * @param saveable   whether My App would save this configuration, finished or unfinished, apart from its application ID
 */
public record PreviewResponse(List<ValidationIssue> issues, Map<String, Request> management, Normalized normalized,
        Map<String, Request> operations, boolean wellFormed, boolean saveable) {

    /**
     * One request, or the reason why there is none.
     *
     * @param variables what its templates may use
     * @param problem   null when the request could be built
     */
    public record Request(String method, String url, Map<String, String> headers, String body,
            List<Variable> variables, String problem) {
    }

    /** @param sample value in this preview as JSON, or null when the sample answer does not give one */
    public record Variable(String name, String sample) {
    }

    /** The first user and space of the sample answer, and its booking information, all as JSON. */
    public record Normalized(String user, String space, String booking, String problem) {
    }
}
