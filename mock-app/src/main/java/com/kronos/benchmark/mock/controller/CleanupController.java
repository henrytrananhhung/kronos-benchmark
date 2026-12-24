package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.CleanupRequest;
import com.kronos.benchmark.mock.dto.CleanupResponse;
import com.kronos.benchmark.mock.mapper.ManagementMapper;
import com.kronos.benchmark.mock.service.CleanupService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class CleanupController {

    private final CleanupService service;
    private final ManagementMapper mapper;

    @PostMapping("${mock.paths.cleanup}")
    public CleanupResponse cleanUp(@Valid @RequestBody CleanupRequest request) {
        return mapper.toResponse(request.batchId(), service.cleanUp(request.batchId()));
    }
}
