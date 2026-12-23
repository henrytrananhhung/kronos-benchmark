package com.kronos.benchmark.portal.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.kronos.benchmark.core.model.access.AccessChangeRequest;
import com.kronos.benchmark.core.model.access.AccessChangeResult;

/**
 * One change of participants and, once the monitor has answered, its outcome.
 *
 * @param result null while the monitor has not answered
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccessChangeResponse(String id, AccessChangeRequest request, AccessChangeResult result) {
}
