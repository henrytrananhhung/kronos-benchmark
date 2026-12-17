package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.PreviewRequest;
import com.kronos.benchmark.portal.dto.response.ExampleResponse;
import com.kronos.benchmark.portal.dto.response.IntegrationExampleResponse;
import com.kronos.benchmark.portal.dto.response.PreviewResponse;
import com.kronos.benchmark.portal.service.ContractArchiveService;
import com.kronos.benchmark.portal.service.ExampleService;
import com.kronos.benchmark.portal.service.IntegrationExampleService;
import com.kronos.benchmark.portal.service.PreviewService;
import jakarta.validation.Valid;
import java.util.List;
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
class ConfigurationController {

    private final ExampleService examples;
    private final PreviewService previews;
    private final IntegrationExampleService integration;
    private final ContractArchiveService contract;

    ConfigurationController(
            ExampleService examples, PreviewService previews, IntegrationExampleService integration,
            ContractArchiveService contract) {
        this.examples = examples;
        this.previews = previews;
        this.integration = integration;
        this.contract = contract;
    }

    @GetMapping("/examples")
    List<ExampleResponse> examples() {
        return examples.findAll();
    }

    /** What seed, audit and cleanup have to understand and answer. */
    @GetMapping("/integration-examples")
    List<IntegrationExampleResponse> integrationExamples() {
        return integration.findAll();
    }

    /** OpenAPI file, JSON Schemas and examples. They contain no data of any application. */
    @GetMapping(path = "/contract", produces = "application/zip")
    ResponseEntity<byte[]> contract() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("kronos-contract.zip").build().toString())
                .body(contract.zip());
    }

    @PostMapping("/previews")
    PreviewResponse preview(@Valid @RequestBody PreviewRequest request) {
        return previews.preview(request.configuration(), request.sampleSeedResponse());
    }
}
