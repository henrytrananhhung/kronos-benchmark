package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.AuditRequest;
import com.kronos.benchmark.mock.dto.AuditSection;
import com.kronos.benchmark.mock.service.AuditReportService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class AuditController {

    private final AuditReportService service;

    @PostMapping("${mock.paths.audit}")
    public Object audit(@Valid @RequestBody AuditRequest request) {
        return request.section() == AuditSection.STATUS
                ? service.status(request.batchId())
                : service.page(request);
    }
}
