package com.kronos.benchmark.core.model.monitoring;

/**
 * One configured value, such as a size or a limit.
 *
 * @param label written by Kronos, never taken from an answer
 * @param value a number or one short word
 * @param unit  or null
 */
public record Setting(String id, String label, String value, String unit) {
}
