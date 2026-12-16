package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.dto.ReservationRequest;
import com.kronos.benchmark.mock.dto.ReservationResponse;
import com.kronos.benchmark.mock.mapper.Money;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.Reservation;
import com.kronos.benchmark.mock.service.ReservationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ReservationController {

    private final ReservationService service;
    private final MockProperties properties;

    ReservationController(ReservationService service, MockProperties properties) {
        this.service = service;
        this.properties = properties;
    }

    @PostMapping("/api/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    ReservationResponse reserve(
            @AuthenticationPrincipal Account account, @Valid @RequestBody ReservationRequest request) {
        Reservation reservation = service.reserve(account, request.vehicleId(), request.spaceId());
        return new ReservationResponse(reservation.reservationId(), reservation.spaceId(), account.vehicleId(),
                reservation.date(), Money.fromMinor(properties.priceMinor()));
    }
}
