package com.kronos.benchmark.worker.client;

import com.kronos.benchmark.core.model.operation.Outcome;

/**
 * How a business API answered one request.
 *
 * @param status 0 when there was no answer
 */
public record BusinessAnswer(int status, Outcome outcome) {
}
