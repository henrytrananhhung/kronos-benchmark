package com.kronos.benchmark.portal.workload.controller;

import com.kronos.benchmark.portal.workload.dto.WorkloadPreview;
import com.kronos.benchmark.portal.workload.dto.WorkloadRequest;
import com.kronos.benchmark.portal.workload.dto.WorkloadSettings;
import com.kronos.benchmark.portal.workload.service.WorkloadService;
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
public class WorkloadController {

    private final WorkloadService workloads;

    @GetMapping
    public WorkloadSettings settings() {
        return workloads.settings();
    }

    /** Sends nothing to any application: only plans. */
    @PostMapping("/preview")
    public WorkloadPreview preview(@Valid @RequestBody WorkloadRequest request) {
        return workloads.preview(request);
    }
}
