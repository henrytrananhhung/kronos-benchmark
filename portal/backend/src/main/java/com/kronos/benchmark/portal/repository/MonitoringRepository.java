package com.kronos.benchmark.portal.repository;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.core.model.monitoring.AccessCheckRequest;
import com.kronos.benchmark.core.model.monitoring.AccessCheckResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringRequest;
import com.kronos.benchmark.core.model.monitoring.MonitoringResult;
import com.kronos.benchmark.core.model.monitoring.MonitoringTarget;
import com.kronos.benchmark.core.model.run.Heartbeat;
import com.kronos.benchmark.core.storage.DataLayout;
import com.kronos.benchmark.core.storage.JsonFiles;
import com.kronos.benchmark.portal.model.Hosting;
import com.kronos.benchmark.portal.model.ProjectApproval;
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
        return read(data.monitoringSettings(applicationId), MonitoringTarget.class);
    }

    public void saveSettings(String applicationId, MonitoringTarget target) {
        JsonFiles.write(data.monitoringSettings(applicationId), target);
    }

    public void deleteSettings(String applicationId) {
        delete(data.monitoringSettings(applicationId));
    }

    public Optional<Hosting> hosting(String applicationId) {
        return read(data.hosting(applicationId), Hosting.class);
    }

    public void saveHosting(String applicationId, Hosting hosting) {
        JsonFiles.write(data.hosting(applicationId), hosting);
    }

    public void deleteHosting(String applicationId) {
        delete(data.hosting(applicationId));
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
        return read(data.projectApprovals(), Document.class).map(Document::approvals).orElse(List.of());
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
                    .map(file -> read(file, MonitoringRequest.class)).flatMap(Optional::stream).toList();
        } catch (IOException e) {
            throw new KronosException("Cannot read " + data.monitoringRequests(), e);
        }
    }

    public Optional<MonitoringRequest> request(String runId) {
        return read(data.monitoringRequest(runId), MonitoringRequest.class);
    }

    public void saveRequest(MonitoringRequest request) {
        JsonFiles.write(data.monitoringRequest(request.runId()), request);
    }

    /** What the monitor has for this request. Empty while its file still belongs to an older one. */
    public Optional<MonitoringResult> result(MonitoringRequest request) {
        return read(data.monitoringResult(request.runId()), MonitoringResult.class)
                .filter(result -> result.token().equals(request.token()));
    }

    public Optional<Path> resultFile(String runId) {
        return Optional.of(data.monitoringResult(runId)).filter(Files::isRegularFile);
    }

    /** The request first: from then on the monitor writes nothing more for this run. */
    public void deleteRun(String runId) {
        delete(data.monitoringRequest(runId));
        delete(data.monitoringResult(runId));
    }

    public Optional<AccessCheckRequest> check(String applicationId) {
        return read(data.accessCheckRequest(applicationId), AccessCheckRequest.class);
    }

    public void saveCheck(String applicationId, AccessCheckRequest check) {
        JsonFiles.write(data.accessCheckRequest(applicationId), check);
    }

    public Optional<AccessCheckResult> checkResult(String applicationId, AccessCheckRequest check) {
        return read(data.accessCheckResult(applicationId), AccessCheckResult.class)
                .filter(result -> result.token().equals(check.token()));
    }

    public void deleteCheck(String applicationId) {
        delete(data.accessCheckRequest(applicationId));
        delete(data.accessCheckResult(applicationId));
    }

    public Optional<Heartbeat> heartbeat() {
        return read(data.monitorHeartbeat(), Heartbeat.class);
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new KronosException("Cannot delete " + file, e);
        }
    }

    /** The monitor replaces and deletes files at any time, so a missing one is normal. */
    private static <T> Optional<T> read(Path file, Class<T> type) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(JsonFiles.read(file, type));
        } catch (KronosException e) {
            if (Files.exists(file)) {
                throw e;
            }
            return Optional.empty();
        }
    }
}
