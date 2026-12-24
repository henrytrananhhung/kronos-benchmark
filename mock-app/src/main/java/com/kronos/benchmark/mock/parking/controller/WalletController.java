package com.kronos.benchmark.mock.parking.controller;

import com.kronos.benchmark.mock.common.exception.ApiException;
import com.kronos.benchmark.mock.common.mapper.Money;
import com.kronos.benchmark.mock.parking.dto.AcceptedResponse;
import com.kronos.benchmark.mock.parking.dto.AccountResponse;
import com.kronos.benchmark.mock.parking.dto.DepositRequest;
import com.kronos.benchmark.mock.parking.mapper.BusinessMapper;
import com.kronos.benchmark.mock.parking.model.Account;
import com.kronos.benchmark.mock.parking.service.BackgroundProcessor;
import com.kronos.benchmark.mock.parking.service.WalletService;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class WalletController {

    private static final int LONGEST_KEY = 100;

    private final WalletService service;
    private final BackgroundProcessor background;
    private final BusinessMapper mapper;

    @GetMapping("/api/account")
    public AccountResponse account(@AuthenticationPrincipal Account account) {
        return new AccountResponse(
                account.userId(), account.vehicleId(), Money.fromMinor(service.balance(account)));
    }

    @PostMapping("/api/wallet/deposits")
    public ResponseEntity<?> deposit(
            @AuthenticationPrincipal Account account,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody DepositRequest request) {
        if (key == null || key.isBlank() || key.length() > LONGEST_KEY) {
            throw ApiException.badRequest("The header Idempotency-Key is missing or not valid");
        }
        if (background.takesDeposits(account)) {
            return ResponseEntity.accepted().body(new AcceptedResponse(
                    background.deposit(account, key, Money.toMinor(request.amount()))));
        }
        WalletService.Receipt receipt = service.deposit(account, key, Money.toMinor(request.amount()));
        return ResponseEntity.ok(mapper.toResponse(receipt.deposit(), receipt.balanceMinor()));
    }
}
