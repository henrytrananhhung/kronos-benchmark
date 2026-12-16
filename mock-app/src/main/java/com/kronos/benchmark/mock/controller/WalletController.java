package com.kronos.benchmark.mock.controller;

import com.kronos.benchmark.mock.dto.AccountResponse;
import com.kronos.benchmark.mock.dto.DepositRequest;
import com.kronos.benchmark.mock.dto.DepositResponse;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.mapper.Money;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.service.WalletService;
import jakarta.validation.Valid;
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

    WalletController(WalletService service) {
        this.service = service;
    }

    @GetMapping("/api/account")
    AccountResponse account(@AuthenticationPrincipal Account account) {
        return new AccountResponse(
                account.userId(), account.vehicleId(), Money.fromMinor(service.balance(account)));
    }

    @PostMapping("/api/wallet/deposits")
    DepositResponse deposit(
            @AuthenticationPrincipal Account account,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody DepositRequest request) {
        if (key == null || key.isBlank() || key.length() > LONGEST_KEY) {
            throw ApiException.badRequest("The header Idempotency-Key is missing or not valid");
        }
        WalletService.Receipt receipt = service.deposit(account, key, Money.toMinor(request.amount()));
        return new DepositResponse(receipt.deposit().depositId(), Money.fromMinor(receipt.deposit().amountMinor()),
                Money.fromMinor(receipt.balanceMinor()));
    }
}
