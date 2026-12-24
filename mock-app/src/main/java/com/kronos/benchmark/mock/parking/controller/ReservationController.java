package com.kronos.benchmark.mock.parking.controller;

import com.kronos.benchmark.mock.parking.config.ParkingProperties;
import com.kronos.benchmark.mock.parking.dto.AcceptedResponse;
import com.kronos.benchmark.mock.parking.dto.ReservationRequest;
import com.kronos.benchmark.mock.parking.mapper.BusinessMapper;
import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.model.Reservation;
import com.kronos.benchmark.mock.parking.service.BackgroundProcessor;
import com.kronos.benchmark.mock.parking.service.ReservationService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class ReservationController {

    private final ReservationService service;
    private final BackgroundProcessor background;
    private final BusinessMapper mapper;
    private final ParkingProperties properties;

    @PostMapping("/api/reservations")
    public ResponseEntity<?> reserve(
            @AuthenticationPrincipal Account account, @Valid @RequestBody ReservationRequest request) {
        if (background.takesReservations(account)) {
            return ResponseEntity.accepted().body(new AcceptedResponse(
                    background.reserve(account, request.vehicleId(), request.spaceId())));
        }
        Reservation reservation = service.reserve(account, request.vehicleId(), request.spaceId());
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toResponse(reservation, properties.priceMinor()));
    }
}
