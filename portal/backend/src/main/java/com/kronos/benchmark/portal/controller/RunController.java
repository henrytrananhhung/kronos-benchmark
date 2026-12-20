package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.StartRunRequest;
import com.kronos.benchmark.portal.dto.request.VisibilityRequest;
import com.kronos.benchmark.portal.dto.response.InfrastructureResponse;
import com.kronos.benchmark.portal.dto.response.PendingCleanup;
import com.kronos.benchmark.portal.dto.response.RunCases;
import com.kronos.benchmark.portal.dto.response.RunProgress;
import com.kronos.benchmark.portal.dto.response.RunSummary;
import com.kronos.benchmark.portal.dto.response.WorkerResponse;
import com.kronos.benchmark.portal.security.CurrentUser;
import com.kronos.benchmark.portal.service.EvidenceArchive;
import com.kronos.benchmark.portal.service.MonitoringService;
import com.kronos.benchmark.portal.service.RunService;
import jakarta.validation.Valid;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

@RestController
@RequestMapping("/api")
class RunController {

    private final RunService runs;
    private final MonitoringService monitoring;

    RunController(RunService runs, MonitoringService monitoring) {
        this.runs = runs;
        this.monitoring = monitoring;
    }

    @GetMapping("/worker")
    WorkerResponse worker(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.worker(user);
    }

    @GetMapping("/runs")
    List<RunSummary> findAll(@RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.findAll(user);
    }

    @PostMapping("/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RunProgress start(@Valid @RequestBody StartRunRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.start(request, user);
    }

    @GetMapping("/runs/{runId}")
    RunProgress find(@PathVariable String runId, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.find(runId, user);
    }

    /** The response cases the run tested. Only their meaning, never a literal of the configuration. */
    @GetMapping("/runs/{runId}/cases")
    RunCases cases(@PathVariable String runId, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.cases(runId, user);
    }

    /** Test data of earlier runs that stands in the way of a run of this application. */
    @GetMapping("/runs/in-the-way")
    List<PendingCleanup> inTheWay(@RequestParam String applicationId,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.inTheWay(applicationId, user);
    }

    /** Removes the test data that the run has kept, or tries again after a failed cleanup. */
    @PostMapping("/runs/{runId}/cleanup")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RunProgress cleanUp(@PathVariable String runId, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.cleanUp(runId, user);
    }

    @PostMapping("/runs/{runId}/cancel")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RunProgress cancel(@PathVariable String runId, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.cancel(runId, user);
    }

    /** Shares the report of a run with everybody who may use this Kronos, or makes it private again. */
    @PutMapping("/runs/{runId}/visibility")
    RunProgress setVisibility(@PathVariable String runId, @Valid @RequestBody VisibilityRequest request,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.setVisibility(runId, request.visibility(), user);
    }

    /** Only for administrators: deletes the report and the evidence of one run. */
    @DeleteMapping("/runs/{runId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String runId, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        runs.delete(runId, user);
    }

    /** The file of the worker, unchanged. Of a report that somebody else shared only the permitted part. */
    @GetMapping("/runs/{runId}/result")
    ResponseEntity<Resource> result(@PathVariable String runId, @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment("kronos-" + runId + ".json"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(runs.result(runId, user));
    }

    /** Measurements of the infrastructure. They come some minutes after the end, so the page asks again while they do. */
    @GetMapping("/runs/{runId}/infrastructure")
    InfrastructureResponse infrastructure(@PathVariable String runId,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.infrastructure(runId, user);
    }

    @PostMapping("/runs/{runId}/infrastructure")
    @ResponseStatus(HttpStatus.ACCEPTED)
    InfrastructureResponse collectInfrastructure(@PathVariable String runId,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        return runs.collectInfrastructure(runId, user);
    }

    @GetMapping("/runs/{runId}/evidence")
    ResponseEntity<StreamingResponseBody> evidence(@PathVariable String runId,
            @RequestAttribute(CurrentUser.ATTRIBUTE) CurrentUser user) {
        Path folder = runs.evidence(runId, user);
        Optional<Path> infrastructure = monitoring.resultFile(runId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment("kronos-" + runId + "-evidence.zip"))
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(output -> EvidenceArchive.write(folder, infrastructure, output));
    }

    private static String attachment(String name) {
        return ContentDisposition.attachment().filename(name).build().toString();
    }
}
