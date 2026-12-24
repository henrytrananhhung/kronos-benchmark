package com.kronos.benchmark.mock.parking.dto;

/** The request is stored and will be decided later. The audit reports its outcome under this ID. */
public record AcceptedResponse(String requestId) {
}
