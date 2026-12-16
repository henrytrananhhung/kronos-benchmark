package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.CustomSeedRequest;
import com.kronos.benchmark.mock.dto.CustomSeedResponse;
import com.kronos.benchmark.mock.mapper.SeedMapper;
import com.kronos.benchmark.mock.service.SeedService;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The same seed in another format, as a participant with an existing seed API would have it. */
@RestController
@Profile("custom-seed")
class CustomSeedController {

    private final SeedService service;
    private final SeedMapper mapper;

    CustomSeedController(SeedService service, SeedMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("${mock.paths.seed}")
    CustomSeedResponse seed(@Valid @RequestBody CustomSeedRequest request) {
        return mapper.toCustom(service.seed(mapper.toService(request)));
    }
}
