package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.integration.ExampleResponse;
import com.kronos.benchmark.portal.dto.integration.IntegrationExampleResponse;
import com.kronos.benchmark.portal.dto.integration.PreviewRequest;
import com.kronos.benchmark.portal.dto.integration.PreviewResponse;
import com.kronos.benchmark.portal.service.integration.ContractArchiveService;
import com.kronos.benchmark.portal.service.integration.ExampleService;
import com.kronos.benchmark.portal.service.integration.IntegrationExampleService;
import com.kronos.benchmark.portal.service.integration.PreviewService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Help for writing a configuration. Nothing is saved, and nothing is sent to an application. */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ConfigurationController {

    private final ExampleService examples;
    private final PreviewService previews;
    private final IntegrationExampleService integration;
    private final ContractArchiveService contract;

    @GetMapping("/examples")
    public List<ExampleResponse> examples() {
        return examples.findAll();
    }

    /** What seed, audit and cleanup have to understand and answer. */
    @GetMapping("/integration-examples")
    public List<IntegrationExampleResponse> integrationExamples() {
        return integration.findAll();
    }

    /** OpenAPI file, JSON Schemas and examples. They contain no data of any application. */
    @GetMapping(path = "/contract", produces = "application/zip")
    public ResponseEntity<byte[]> contract() {
        return download("kronos-contract.zip", contract.contract());
    }

    /** The guides for participants together with the contract, for reading offline and for coding agents. */
    @GetMapping(path = "/documentation", produces = "application/zip")
    public ResponseEntity<byte[]> documentation() {
        return download("kronos-documentation.zip", contract.documentation());
    }

    @PostMapping("/previews")
    public PreviewResponse preview(@Valid @RequestBody PreviewRequest request) {
        return previews.preview(request.configuration(), request.sampleSeedResponse());
    }

    private static ResponseEntity<byte[]> download(String name, byte[] content) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name).build().toString())
                .body(content);
    }
}
