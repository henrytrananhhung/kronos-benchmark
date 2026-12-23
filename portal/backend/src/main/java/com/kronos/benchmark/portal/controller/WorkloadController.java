package com.kronos.benchmark.portal.controller;

import com.kronos.benchmark.portal.dto.request.WorkloadRequest;
import com.kronos.benchmark.portal.dto.response.WorkloadPreview;
import com.kronos.benchmark.portal.dto.response.WorkloadSettings;
import com.kronos.benchmark.portal.service.WorkloadService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/workloads")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class WorkloadController {

    private final WorkloadService workloads;

    @GetMapping
    WorkloadSettings settings() {
        return workloads.settings();
    }

    /** Sends nothing to any application: only plans. */
    @PostMapping("/preview")
    WorkloadPreview preview(@Valid @RequestBody WorkloadRequest request) {
        return workloads.preview(request.preset(), request.toRunOptions());
    }
}
