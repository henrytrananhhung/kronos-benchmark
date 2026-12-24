package com.kronos.benchmark.mock.parking.controller;

import com.kronos.benchmark.mock.common.config.MockProperties;
import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.dto.SeedRequest;
import com.kronos.benchmark.mock.parking.dto.SeedResponse;
import com.kronos.benchmark.mock.parking.mapper.SeedMapper;
import com.kronos.benchmark.mock.parking.service.SeedService;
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
public class SeedController {

    private final SeedService service;
    private final SeedMapper mapper;
    private final MockProperties settings;
    private final ParkingProperties parking;

    @PostMapping("${mock.paths.seed}")
    public SeedResponse seed(@Valid @RequestBody SeedRequest request) {
        return mapper.toStandard(service.seed(mapper.toService(request)), parking, settings.userLogin());
    }
}
