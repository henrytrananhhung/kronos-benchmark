package com.kronos.benchmark.mock.parking.controller;

import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.dto.SpacesResponse;
import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.service.ReservationService;
import java.util.stream.IntStream;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class SpaceController {

    private final ReservationService service;
    private final ParkingProperties properties;

    @GetMapping("/api/spaces")
    public SpacesResponse spaces(@AuthenticationPrincipal Account account) {
        ReservationService.Board board = service.board(account);
        return new SpacesResponse(board.date(), IntStream.rangeClosed(1, properties.spaces())
                .mapToObj(id -> new SpacesResponse.Space(id, id, board.reservedSpaces().contains(id)))
                .toList());
    }
}
