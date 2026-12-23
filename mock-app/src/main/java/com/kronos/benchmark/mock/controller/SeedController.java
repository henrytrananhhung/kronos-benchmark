package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.SeedRequest;
import com.kronos.benchmark.mock.dto.SeedResponse;
import com.kronos.benchmark.mock.mapper.SeedMapper;
import com.kronos.benchmark.mock.service.SeedService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("!custom-seed")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class SeedController {

    private final SeedService service;
    private final SeedMapper mapper;

    @PostMapping("${mock.paths.seed}")
    SeedResponse seed(@Valid @RequestBody SeedRequest request) {
        return mapper.toStandard(service.seed(mapper.toService(request)));
    }
}
