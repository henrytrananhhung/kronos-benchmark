package com.kronos.benchmark.worker.monitoring;

import com.kronos.benchmark.core.model.access.AccessChangeKind;
import java.util.Map;
import tools.jackson.databind.node.ObjectNode;

/**
 * The result of a change that {@link IapPolicy} made.
 *
 * @param policy   the changed policy, a copy; the original is unchanged
 * @param outcomes per address: {@code ADDED}, {@code ALREADY_PRESENT}, {@code REMOVED}, {@code NOT_PRESENT} or
 *                 {@code OUTSIDE_KRONOS}
 * @param changed  whether Google needs to be asked at all
 */
record PolicyEdit(ObjectNode policy, Map<String, AccessChangeKind> outcomes, boolean changed) {
}
