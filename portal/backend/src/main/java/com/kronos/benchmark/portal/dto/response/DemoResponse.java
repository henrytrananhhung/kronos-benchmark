package com.kronos.benchmark.portal.dto.response;

/**
 * @param available whether the portal can create the demo with its key
 * @param id        the application ID of the demo
 */
public record DemoResponse(boolean available, String id) {
}
