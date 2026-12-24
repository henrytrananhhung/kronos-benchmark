package com.kronos.benchmark.mock.parking.dto;

public record CleanupResponse(String batchId, String status, Deleted deleted, Remaining remaining) {

    public record Deleted(int users, int reservations) {
    }

    public record Remaining(int users, int reservations, int pendingOperations) {
    }
}
