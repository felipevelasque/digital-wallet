package com.felipevelasque.wallet.deposit.controller;

import com.felipevelasque.wallet.deposit.dto.DepositRequest;
import com.felipevelasque.wallet.deposit.dto.DepositResponse;
import com.felipevelasque.wallet.deposit.service.DepositService;
import com.felipevelasque.wallet.idempotency.IdempotencyHeaders;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyKey;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/deposits")
public class DepositController {

    private final DepositService depositService;

    public DepositController(DepositService depositService) {
        this.depositService = depositService;
    }

    // required = false: a missing key is reported by IdempotencyKey with its own error code.
    @PostMapping
    public ResponseEntity<DepositResponse> deposit(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        IdempotentResult<DepositResponse> result =
                depositService.deposit(UUID.fromString(jwt.getSubject()), idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).headers(IdempotencyHeaders.of(result)).body(result.response());
    }
}
