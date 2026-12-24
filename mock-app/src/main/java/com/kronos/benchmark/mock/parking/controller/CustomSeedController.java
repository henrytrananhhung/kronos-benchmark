package com.kronos.benchmark.mock.parking.controller;

import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.dto.CustomSeedRequest;
import com.kronos.benchmark.mock.parking.dto.CustomSeedResponse;
import com.kronos.benchmark.mock.parking.mapper.SeedMapper;
import com.kronos.benchmark.mock.parking.service.SeedService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The same seed in another format, as a participant with an existing seed API would have it. */
@RestController
@Profile("custom-seed")
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class CustomSeedController {

    private final SeedService service;
    private final SeedMapper mapper;
    private final ParkingProperties properties;

    @PostMapping("${mock.paths.seed}")
    public CustomSeedResponse seed(@Valid @RequestBody CustomSeedRequest request) {
        return mapper.toCustom(service.seed(mapper.toService(request)), properties);
    }
}
