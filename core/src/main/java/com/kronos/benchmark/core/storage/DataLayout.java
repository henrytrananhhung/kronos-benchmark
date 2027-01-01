package com.kronos.benchmark.core.storage;

import com.kronos.benchmark.core.model.run.GeneratorSamples;
import java.nio.file.Path;
import java.time.YearMonth;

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

    /**
     * The version of the files under {@link #owners()}, {@code {"version": 2}} since application roles (decision 106). A
     * portal refuses to start on a higher version, and a rollback refuses an older portal than the data.
     */
    public Path dataSchema() {
        return owners().resolve("schema.json");
    }

    /** What people changed in the portal: sharing, approvals, deletions. One JSON object per line, one file a month. */
    public Path portalAudit(YearMonth month) {
        return root.resolve("audit").resolve("portal-" + month + ".jsonl");
    }

    public Path audit() {
        return root.resolve("audit");
    }

    public Path applicationOwners() {
        return owners().resolve("applications");
    }

    /** Stays when the application is deleted, so that nobody else can take over its ID and its history. */
    public Path applicationOwner(String applicationId) {
        return applicationOwners().resolve(applicationId + ".json");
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

    /**
     * An empty file: an administrator asks the VM to stop Kronos and itself (decision 112). The VM deletes it before it
     * does anything, and the portal deletes it when no answer comes: whoever deletes it decides.
     */
    public Path stopRequest() {
        return root.resolve("platform").resolve("stop-request");
    }

    /** Written by the VM: whether it stops, and if not, why. */
    public Path stopAnswer() {
        return root.resolve("platform").resolve("stop-answer.json");
    }

    public Path activeRun() {
        return state().resolve("active-run.json");
    }

    /**
     * Written only by the VM: which raw files of a finished run are in Cloud Storage (decision 120). Apart from the folder
     * of the run, so that the evidence of a run stays what the worker wrote. Never there on one computer.
     */
    public Path archivedEvidence(String runId) {
        return root.resolve("evidence").resolve("archived").resolve(runId + ".json");
    }

    /** The portal asks the VM to bring these raw files back to the disk. Its content is only the time of the question. */
    public Path evidenceRequest(String runId) {
        return root.resolve("evidence").resolve("requests").resolve(runId);
    }

    /** The infrastructure that an application names for its reports. Only for the portal. */
    public Path monitoringSettings(String applicationId) {
        return owners().resolve("monitoring").resolve(applicationId + ".json");
    }

    /** The Google Cloud projects that administrators have approved. Only for the portal. */
    public Path projectApprovals() {
        return owners().resolve("projects.json");
    }

    /**
     * Written only by the portal. Together with the results this is all that the monitor sees: it has no access to runs,
     * configurations or secrets.
     */
    public Path monitoringRequests() {
        return root.resolve("monitoring").resolve("requests").resolve("runs");
    }

    public Path monitoringRequest(String runId) {
        return monitoringRequests().resolve(runId + ".json");
    }

    /** Written by the monitor, and deleted by the portal together with a report. */
    public Path monitoringResults() {
        return root.resolve("monitoring").resolve("results").resolve("runs");
    }

    public Path monitoringResult(String runId) {
        return monitoringResults().resolve(runId + ".json");
    }

    public Path accessCheckRequests() {
        return root.resolve("monitoring").resolve("requests").resolve("checks");
    }

    public Path accessCheckRequest(String applicationId) {
        return accessCheckRequests().resolve(applicationId + ".json");
    }

    public Path accessCheckResults() {
        return root.resolve("monitoring").resolve("results").resolve("checks");
    }

    public Path accessCheckResult(String applicationId) {
        return accessCheckResults().resolve(applicationId + ".json");
    }

    /** Written by the monitor while an official run on Google Cloud waits; read by the worker (decision 108). */
    public Path monitoringReadiness() {
        return root.resolve("monitoring").resolve("results").resolve("readiness");
    }

    public Path monitoringReadiness(String runId) {
        return monitoringReadiness().resolve(runId + ".json");
    }

    /** Per application: where it runs, what is not part of it, and who confirmed it. Only for the portal (decision 108). */
    public Path hosting(String applicationId) {
        return owners().resolve("hosting").resolve(applicationId + ".json");
    }

    /** Sign of life of the monitor, next to its results because it can write nowhere else. */
    public Path monitorHeartbeat() {
        return root.resolve("monitoring").resolve("results").resolve("heartbeat.json");
    }

    /** Changes of participant access, written only by the portal and read by the monitor (decision 107). */
    public Path accessRequests() {
        return root.resolve("access").resolve("requests");
    }

    public Path accessRequest(String id) {
        return accessRequests().resolve(id + ".json");
    }

    /** Written only by the monitor: the participants it read, its results, its audit and its sign of life. */
    public Path accessState() {
        return root.resolve("access").resolve("state");
    }

    public Path participants() {
        return accessState().resolve("participants.json");
    }

    public Path accessChanges() {
        return accessState().resolve("changes");
    }

    public Path accessChange(String id) {
        return accessChanges().resolve(id + ".json");
    }

    public Path accessAudit(YearMonth month) {
        return accessState().resolve("audit-" + month + ".jsonl");
    }

    /** Apart from {@link #monitorHeartbeat()}: a failing access task never makes the monitor look unhealthy. */
    public Path accessHeartbeat() {
        return accessState().resolve("heartbeat.json");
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

    /** The load generator per second of one execution. Missing in runs before Phase 7, Checkpoint C. */
    public Path generatorSamples(String runId, String executionId) {
        return run(runId).resolve("executions").resolve(executionId).resolve(GeneratorSamples.FILE);
    }
}
