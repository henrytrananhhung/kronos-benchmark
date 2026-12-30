package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.config.ParkingProperties;
import com.kronos.benchmark.mock.dto.SpacesResponse;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.Board;
import com.kronos.benchmark.mock.service.ReservationService;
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
        Board board = service.board(account);
        return new SpacesResponse(board.date(), IntStream.rangeClosed(1, properties.spaces())
                .mapToObj(id -> new SpacesResponse.Space(id, id, board.reservedSpaces().contains(id)))
                .toList());
    }
}
