package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.dto.CustomClaimRequest;
import com.kronos.benchmark.mock.dto.CustomLotsResponse;
import com.kronos.benchmark.mock.dto.CustomResultResponse;
import com.kronos.benchmark.mock.dto.CustomTopUpRequest;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.Reservation;
import com.kronos.benchmark.mock.service.ReservationService;
import com.kronos.benchmark.mock.service.WalletService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The same business functions with other paths, names, data types and answers. */
@RestController
@Profile("custom-seed")
@RequestMapping("/v2")
class CustomBusinessController {

    private static final Map<String, String> REFUSALS = Map.of(
            "SPACE_ALREADY_RESERVED", "OCCUPIED",
            "VEHICLE_ALREADY_RESERVED", "ONE_PER_CAR");

    private final ReservationService reservations;
    private final WalletService wallet;
    private final MockProperties properties;

    CustomBusinessController(ReservationService reservations, WalletService wallet, MockProperties properties) {
        this.reservations = reservations;
        this.wallet = wallet;
        this.properties = properties;
    }

    @PutMapping("/lots/{lot}/claim")
    ResponseEntity<CustomResultResponse> claim(@AuthenticationPrincipal Account account, @PathVariable int lot,
            @Valid @RequestBody CustomClaimRequest request) {
        requireBookingDay(account, request.day());
        try {
            Reservation reservation = reservations.reserve(account, request.car().id(), lot);
            return ResponseEntity.ok()
                    .header("X-Claim-Number", reservation.reservationId())
                    .body(CustomResultResponse.OK);
        } catch (ApiException e) {
            String why = REFUSALS.get(e.code());
            if (why == null) {
                throw e;
            }
            return ResponseEntity.ok(CustomResultResponse.denied(why));
        }
    }

    @PostMapping("/balance/top-ups")
    CustomResultResponse topUp(
            @AuthenticationPrincipal Account account, @Valid @RequestBody CustomTopUpRequest request) {
        wallet.deposit(account, request.requestId(), request.cents());
        return CustomResultResponse.OK;
    }

    @GetMapping("/lots")
    CustomLotsResponse lots(@AuthenticationPrincipal Account account, @RequestParam LocalDate day) {
        requireBookingDay(account, day);
        ReservationService.Board board = reservations.board(account);
        return new CustomLotsResponse(new CustomLotsResponse.Data(IntStream.rangeClosed(1, properties.spaces())
                .mapToObj(id -> new CustomLotsResponse.Lot(
                        String.valueOf(id), board.reservedSpaces().contains(id) ? "TAKEN" : "FREE"))
                .toList()));
    }

    private void requireBookingDay(Account account, LocalDate day) {
        if (!reservations.board(account).date().equals(day)) {
            throw ApiException.badRequest("Only the booking day of the user is available");
        }
    }
}
