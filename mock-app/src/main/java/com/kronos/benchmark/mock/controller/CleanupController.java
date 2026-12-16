package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.CleanupRequest;
import com.kronos.benchmark.mock.dto.CleanupResponse;
import com.kronos.benchmark.mock.service.CleanupService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CleanupController {

    private final CleanupService service;

    CleanupController(CleanupService service) {
        this.service = service;
    }

    @PostMapping("${mock.paths.cleanup}")
    CleanupResponse cleanUp(@Valid @RequestBody CleanupRequest request) {
        CleanupService.Deleted deleted = service.cleanUp(request.batchId());
        return new CleanupResponse(request.batchId(), "CLEAN",
                new CleanupResponse.Deleted(deleted.users(), deleted.reservations()),
                new CleanupResponse.Remaining(0, 0, 0));
    }
}
