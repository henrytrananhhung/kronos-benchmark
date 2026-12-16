package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.SeedRequest;
import com.kronos.benchmark.mock.dto.SeedResponse;
import com.kronos.benchmark.mock.mapper.SeedMapper;
import com.kronos.benchmark.mock.service.SeedService;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!custom-seed")
class SeedController {

    private final SeedService service;
    private final SeedMapper mapper;

    SeedController(SeedService service, SeedMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("${mock.paths.seed}")
    SeedResponse seed(@Valid @RequestBody SeedRequest request) {
        return mapper.toStandard(service.seed(mapper.toService(request)));
    }
}
