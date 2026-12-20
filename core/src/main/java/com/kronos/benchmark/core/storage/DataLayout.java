package com.kronos.benchmark.core.storage;

import java.nio.file.Path;

/** Where portal and worker find their shared files. None of them may contain credentials. */
public record DataLayout(Path root) {

    /** Configurations that were saved in the portal. */
    public Path applications() {
        return root.resolve("applications");
    }

    public Path application(String applicationId) {
        return applications().resolve(applicationId + ".json");
    }

    /** Who owns what, and which targets are approved. Written only by the portal; the worker needs none of it. */
    public Path owners() {
        return root.resolve("owners");
    }

    /** Stays when the application is deleted, so that nobody else can take over its ID and its history. */
    public Path applicationOwner(String applicationId) {
        return owners().resolve("applications").resolve(applicationId + ".json");
    }

    /**
     * Owner and visibility of a run. Stays, with the time of the deletion, when the report is deleted: whatever adds
     * files to a run later must skip a run that is marked as deleted.
     */
    public Path runOwnership(String runId) {
        return runOwnerships().resolve(runId + ".json");
    }

    public Path runOwnerships() {
        return owners().resolve("runs");
    }

    public Path targetApprovals() {
        return owners().resolve("targets.json");
    }

    /** Runs that the portal has asked for. The worker deletes a request when it is done with it. */
    public Path requests() {
        return root.resolve("requests");
    }

    public Path request(String runId) {
        return requests().resolve(runId + ".json");
    }

    /** An empty file that asks the worker to stop a run. */
    public Path cancelRequest(String runId) {
        return requests().resolve(runId + ".cancel");
    }

    /** An empty file that asks the worker to remove the test data that a finished run has kept. */
    public Path cleanupRequest(String runId) {
        return requests().resolve(runId + ".cleanup");
    }

    public Path state() {
        return root.resolve("state");
    }

    public Path heartbeat() {
        return state().resolve("heartbeat.json");
    }

    /** Markers of batches whose test data may still exist. */
    public Path openBatches() {
        return state().resolve("open-batches");
    }

    /**
     * Written by an administrator before an update of a shared deployment. While it exists, the portal starts no
     * benchmark and no cleanup; runs that were already asked for go on. Never written by the portal or the worker.
     */
    public Path maintenance() {
        return state().resolve("maintenance.json");
    }

    public Path activeRun() {
        return state().resolve("active-run.json");
    }

    public Path runs() {
        return root.resolve("runs");
    }

    public Path run(String runId) {
        return runs().resolve(runId);
    }

    public Path runSpec(String runId) {
        return run(runId).resolve("run-spec.json");
    }

    public Path status(String runId) {
        return run(runId).resolve("status.json");
    }

    public Path result(String runId) {
        return run(runId).resolve("result.json");
    }
}
