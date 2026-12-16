package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.AuditRequest;
import com.kronos.benchmark.mock.service.AuditReportService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuditController {

    private final AuditReportService service;

    AuditController(AuditReportService service) {
        this.service = service;
    }

    @PostMapping("${mock.paths.audit}")
    Object audit(@Valid @RequestBody AuditRequest request) {
        return request.section() == AuditRequest.Section.STATUS
                ? service.status(request.batchId())
                : service.page(request);
    }
}
