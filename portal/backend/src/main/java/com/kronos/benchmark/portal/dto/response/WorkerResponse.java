package com.kronos.benchmark.portal.dto.response;

import java.util.List;

/**
 * @param available           whether a worker waits for requests
 * @param activeRunId         the run in progress, also one of the command line, or null
 * @param blockedApplications applications whose earlier test data is not removed yet
 */
public record WorkerResponse(boolean available, String activeRunId, List<String> blockedApplications) {
}
