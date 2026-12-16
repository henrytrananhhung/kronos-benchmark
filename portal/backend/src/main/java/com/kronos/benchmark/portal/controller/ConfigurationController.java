package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.PreviewRequest;
import com.kronos.benchmark.portal.dto.response.ExampleResponse;
import com.kronos.benchmark.portal.dto.response.PreviewResponse;
import com.kronos.benchmark.portal.service.ExampleService;
import com.kronos.benchmark.portal.service.PreviewService;
import jakarta.validation.Valid;
import java.util.List;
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

    ConfigurationController(ExampleService examples, PreviewService previews) {
        this.examples = examples;
        this.previews = previews;
    }

    @GetMapping("/examples")
    List<ExampleResponse> examples() {
        return examples.findAll();
    }

    @PostMapping("/previews")
    PreviewResponse preview(@Valid @RequestBody PreviewRequest request) {
        return previews.preview(request.configuration(), request.sampleSeedResponse());
    }
}
