package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.StartRunRequest;
import com.kronos.benchmark.portal.dto.response.PendingCleanup;
import com.kronos.benchmark.portal.dto.response.RunCases;
import com.kronos.benchmark.portal.dto.response.RunProgress;
import com.kronos.benchmark.portal.dto.response.RunSummary;
import com.kronos.benchmark.portal.dto.response.WorkerResponse;
import com.kronos.benchmark.portal.service.EvidenceArchive;
import com.kronos.benchmark.portal.service.RunService;
import jakarta.validation.Valid;
import java.nio.file.Path;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    RunController(RunService runs) {
        this.runs = runs;
    }

    @GetMapping("/worker")
    WorkerResponse worker() {
        return runs.worker();
    }

    @GetMapping("/runs")
    List<RunSummary> findAll() {
        return runs.findAll();
    }

    @PostMapping("/runs")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RunProgress start(@Valid @RequestBody StartRunRequest request) {
        return runs.start(request);
    }

    @GetMapping("/runs/{runId}")
    RunProgress find(@PathVariable String runId) {
        return runs.find(runId);
    }

    /** The response cases the run tested. Only their meaning, never a literal of the configuration. */
    @GetMapping("/runs/{runId}/cases")
    RunCases cases(@PathVariable String runId) {
        return runs.cases(runId);
    }

    /** Test data of earlier runs that stands in the way of a run of this application. */
    @GetMapping("/runs/in-the-way")
    List<PendingCleanup> inTheWay(@RequestParam String applicationId) {
        return runs.inTheWay(applicationId);
    }

    /** Removes the test data that the run has kept, or tries again after a failed cleanup. */
    @PostMapping("/runs/{runId}/cleanup")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RunProgress cleanUp(@PathVariable String runId) {
        return runs.cleanUp(runId);
    }

    @PostMapping("/runs/{runId}/cancel")
    @ResponseStatus(HttpStatus.ACCEPTED)
    RunProgress cancel(@PathVariable String runId) {
        return runs.cancel(runId);
    }

    /** The file of the worker, unchanged. */
    @GetMapping("/runs/{runId}/result")
    ResponseEntity<Resource> result(@PathVariable String runId) {
        Path file = runs.result(runId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment("kronos-" + runId + ".json"))
                .contentType(MediaType.APPLICATION_JSON)
                .body(new FileSystemResource(file));
    }

    @GetMapping("/runs/{runId}/evidence")
    ResponseEntity<StreamingResponseBody> evidence(@PathVariable String runId) {
        Path folder = runs.evidence(runId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, attachment("kronos-" + runId + "-evidence.zip"))
                .contentType(MediaType.parseMediaType("application/zip"))
                .body(output -> EvidenceArchive.write(folder, output));
    }

    private static String attachment(String name) {
        return ContentDisposition.attachment().filename(name).build().toString();
    }
}
