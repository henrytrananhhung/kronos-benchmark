package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.dto.SpacesResponse;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.service.ReservationService;
import java.util.stream.IntStream;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SpaceController {

    private final ReservationService service;
    private final MockProperties properties;

    SpaceController(ReservationService service, MockProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @GetMapping("/api/spaces")
    SpacesResponse spaces(@AuthenticationPrincipal Account account) {
        ReservationService.Board board = service.board(account);
        return new SpacesResponse(board.date(), IntStream.rangeClosed(1, properties.spaces())
                .mapToObj(id -> new SpacesResponse.Space(id, id, board.reservedSpaces().contains(id)))
                .toList());
    }
}
