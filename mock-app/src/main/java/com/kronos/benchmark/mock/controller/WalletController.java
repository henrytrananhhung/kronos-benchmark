package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.AcceptedResponse;
import com.kronos.benchmark.mock.dto.AccountResponse;
import com.kronos.benchmark.mock.dto.DepositRequest;
import com.kronos.benchmark.mock.dto.DepositResponse;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.mapper.Money;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.service.BackgroundProcessor;
import com.kronos.benchmark.mock.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class WalletController {

    private static final int LONGEST_KEY = 100;

    private final WalletService service;
    private final BackgroundProcessor background;

    WalletController(WalletService service, BackgroundProcessor background) {
        this.service = service;
        this.background = background;
    }

    @GetMapping("/api/account")
    AccountResponse account(@AuthenticationPrincipal Account account) {
        return new AccountResponse(
                account.userId(), account.vehicleId(), Money.fromMinor(service.balance(account)));
    }

    @PostMapping("/api/wallet/deposits")
    ResponseEntity<?> deposit(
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
        return ResponseEntity.ok(new DepositResponse(receipt.deposit().depositId(),
                Money.fromMinor(receipt.deposit().amountMinor()), Money.fromMinor(receipt.balanceMinor())));
    }
}
