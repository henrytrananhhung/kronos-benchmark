package com.kronos.benchmark.core.model.operation;

import java.util.Map;

/**
 * One business request, ready to send except for the user's login headers.
 *
 * @param path    encoded path with query
 * @param headers headers from the configuration, never login data
 * @param body    JSON text, or null when the operation has no body
 */
public record PreparedRequest(String method, String path, Map<String, String> headers, String body) {

    public PreparedRequest {
        headers = Map.copyOf(headers);
    }
}
