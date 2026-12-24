package com.kronos.benchmark.portal.monitoring.dto;

import com.kronos.benchmark.core.model.monitoring.ResourceType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * @param notUsed kinds that the application does not use, for which Kronos could not look because their API is disabled
 *                in the project (decision 108). Empty or absent when there are none
 */
public record ConfirmationRequest(@Size(max = 5) List<@NotNull ResourceType> notUsed) {
}
