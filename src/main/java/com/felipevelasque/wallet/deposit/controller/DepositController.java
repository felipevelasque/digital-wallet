package com.felipevelasque.wallet.deposit.controller;

import com.felipevelasque.wallet.deposit.dto.DepositRequest;
import com.felipevelasque.wallet.deposit.dto.DepositResponse;
import com.felipevelasque.wallet.deposit.service.DepositService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/deposits")
public class DepositController {

    private final DepositService depositService;

    public DepositController(DepositService depositService) {
        this.depositService = depositService;
    }

    /** Deposits into the authenticated user's own account: the account comes from the token. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DepositResponse deposit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DepositRequest request) {
        return depositService.deposit(UUID.fromString(jwt.getSubject()), request);
    }
}
