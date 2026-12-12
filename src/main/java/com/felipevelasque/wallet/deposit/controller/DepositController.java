package com.felipevelasque.wallet.deposit.controller;

import com.felipevelasque.wallet.deposit.dto.DepositRequest;
import com.felipevelasque.wallet.deposit.dto.DepositResponse;
import com.felipevelasque.wallet.deposit.service.DepositService;
import com.felipevelasque.wallet.idempotency.IdempotencyHeaders;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyKey;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Deposits")
@RequestMapping("/api/v1/deposits")
public class DepositController {

    private final DepositService depositService;

    public DepositController(DepositService depositService) {
        this.depositService = depositService;
    }

    // required = false: a missing key is reported by IdempotencyKey with its own error code.
    @PostMapping
    @ApiResponse(responseCode = "201", description = "Deposit recorded.",
            headers = @Header(name = IdempotencyHeaders.REPLAYED, description = "true when this is a replay of an earlier response."))
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR, IDEMPOTENCY_KEY_REQUIRED, INVALID_IDEMPOTENCY_KEY")
    @ApiResponse(responseCode = "422", description = "IDEMPOTENCY_KEY_REUSED: same key, different request.")
    @ApiResponse(responseCode = "503", description = "ACCOUNT_BUSY: lock not acquired in 3 s; retry after Retry-After.")
    public ResponseEntity<DepositResponse> deposit(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(required = true, description = "A fresh UUID per operation; resending it replays the first response (ADR 20).")
            @RequestHeader(name = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody DepositRequest request) {
        IdempotentResult<DepositResponse> result =
                depositService.deposit(UUID.fromString(jwt.getSubject()), idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).headers(IdempotencyHeaders.of(result)).body(result.response());
    }
}
