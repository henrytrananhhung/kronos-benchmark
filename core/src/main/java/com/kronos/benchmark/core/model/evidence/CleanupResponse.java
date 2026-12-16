package com.kronos.benchmark.core.model.evidence;

public record CleanupResponse(String batchId, Status status, Remaining remaining) {

    public enum Status {
        CLEAN,
        IN_PROGRESS
    }

    public record Remaining(long users, long reservations, long pendingOperations) {

        public boolean nothing() {
            return users == 0 && reservations == 0 && pendingOperations == 0;
        }
    }
}
