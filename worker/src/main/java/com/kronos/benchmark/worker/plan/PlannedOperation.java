package com.kronos.benchmark.worker.plan;

import com.kronos.benchmark.core.model.operation.BenchmarkOperation;
import java.util.UUID;

/**
 * One prepared operation.
 *
 * @param index  position in the plan. k6 takes the next index when an iteration really starts, so a dropped arrival
 *               uses none
 * @param user   position of the user in the seeded batch
 * @param space  position of the space, or -1
 * @param amountMinor deposit in minor units, or 0
 */
public record PlannedOperation(int index, BenchmarkOperation type, int user, int space, long amountMinor, UUID uuid) {
}
