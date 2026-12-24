package com.kronos.benchmark.mock.parking.controller;

import com.kronos.benchmark.mock.parking.dto.CleanupRequest;
import com.kronos.benchmark.mock.parking.dto.CleanupResponse;
import com.kronos.benchmark.mock.parking.mapper.ManagementMapper;
import com.kronos.benchmark.mock.parking.service.CleanupService;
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
