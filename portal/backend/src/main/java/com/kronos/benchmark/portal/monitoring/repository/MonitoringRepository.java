package com.kronos.benchmark.portal.monitoring.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.monitoring.model.Hosting;
import com.kronos.benchmark.portal.monitoring.model.ProjectApproval;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/**
 * Monitoring settings, approved projects, and the files that the portal and the monitor exchange. The monitor reads the
 * requests and writes the results; the portal does the opposite, and deletes both with a report.
 */
@Repository
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class MonitoringRepository {

    private static final String JSON = ".json";

    private final DataLayout data;

    public Optional<MonitoringTarget> settings(String applicationId) {
        return JsonFiles.find(data.monitoringSettings(applicationId), MonitoringTarget.class);
    }

    public void saveSettings(String applicationId, MonitoringTarget target) {
        JsonFiles.write(data.monitoringSettings(applicationId), target);
    }

    public void deleteSettings(String applicationId) {
        JsonFiles.delete(data.monitoringSettings(applicationId));
    }

    public Optional<Hosting> hosting(String applicationId) {
        return JsonFiles.find(data.hosting(applicationId), Hosting.class);
    }

    public void saveHosting(String applicationId, Hosting hosting) {
        JsonFiles.write(data.hosting(applicationId), hosting);
    }

    public void deleteHosting(String applicationId) {
        JsonFiles.delete(data.hosting(applicationId));
    }

    public synchronized Optional<ProjectApproval> approval(String owner, String projectId) {
        return approvals().stream().filter(approval -> isFor(approval, owner, projectId)).findFirst();
    }

    public synchronized void saveApproval(ProjectApproval approval) {
        write(Stream.concat(
                approvals().stream().filter(other -> !isFor(other, approval.owner(), approval.projectId())),
                Stream.of(approval)).toList());
    }

    public synchronized void deleteApproval(String owner, String projectId) {
        write(approvals().stream().filter(approval -> !isFor(approval, owner, projectId)).toList());
    }

    private static boolean isFor(ProjectApproval approval, String owner, String projectId) {
        return Objects.equals(approval.owner(), owner) && approval.projectId().equals(projectId);
    }

    private List<ProjectApproval> approvals() {
        return JsonFiles.find(data.projectApprovals(), Document.class).map(Document::approvals).orElse(List.of());
    }

    private void write(List<ProjectApproval> approvals) {
        JsonFiles.write(data.projectApprovals(), new Document(approvals));
    }

    private record Document(List<ProjectApproval> approvals) {
    }

    public List<MonitoringRequest> requests() {
        if (!Files.isDirectory(data.monitoringRequests())) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(data.monitoringRequests())) {
            return files.filter(file -> file.getFileName().toString().endsWith(JSON)).sorted().toList().stream()
                    .map(file -> JsonFiles.find(file, MonitoringRequest.class)).flatMap(Optional::stream).toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + data.monitoringRequests(), e);
        }
    }

    public Optional<MonitoringRequest> request(String runId) {
        return JsonFiles.find(data.monitoringRequest(runId), MonitoringRequest.class);
    }

    public void saveRequest(MonitoringRequest request) {
        JsonFiles.write(data.monitoringRequest(request.runId()), request);
    }

    /** What the monitor has for this request. Empty while its file still belongs to an older one. */
    public Optional<MonitoringResult> result(MonitoringRequest request) {
        return JsonFiles.find(data.monitoringResult(request.runId()), MonitoringResult.class)
                .filter(result -> result.token().equals(request.token()));
    }

    public Optional<Path> resultFile(String runId) {
        return Optional.of(data.monitoringResult(runId)).filter(Files::isRegularFile);
    }

    /** The request first: from then on the monitor writes nothing more for this run. */
    public void deleteRun(String runId) {
        JsonFiles.delete(data.monitoringRequest(runId));
        JsonFiles.delete(data.monitoringResult(runId));
    }

    public Optional<AccessCheckRequest> check(String applicationId) {
        return JsonFiles.find(data.accessCheckRequest(applicationId), AccessCheckRequest.class);
    }

    public void saveCheck(String applicationId, AccessCheckRequest check) {
        JsonFiles.write(data.accessCheckRequest(applicationId), check);
    }

    public Optional<AccessCheckResult> checkResult(String applicationId, AccessCheckRequest check) {
        return JsonFiles.find(data.accessCheckResult(applicationId), AccessCheckResult.class)
                .filter(result -> result.token().equals(check.token()));
    }

    public void deleteCheck(String applicationId) {
        JsonFiles.delete(data.accessCheckRequest(applicationId));
        JsonFiles.delete(data.accessCheckResult(applicationId));
    }

    public Optional<Heartbeat> heartbeat() {
        return JsonFiles.find(data.monitorHeartbeat(), Heartbeat.class);
    }
}
