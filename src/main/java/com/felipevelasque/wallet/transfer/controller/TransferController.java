package com.felipevelasque.wallet.transfer.controller;

import com.felipevelasque.wallet.idempotency.IdempotencyHeaders;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyKey;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import com.felipevelasque.wallet.transfer.dto.DailyLimitResponse;
import com.felipevelasque.wallet.transfer.dto.TransferRequest;
import com.felipevelasque.wallet.transfer.dto.TransferResponse;
import com.felipevelasque.wallet.transfer.service.DailyLimitService;
import com.felipevelasque.wallet.transfer.service.TransferService;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@Tag(name = "Transfers")
@RequestMapping("/api/v1/transfers")
public class TransferController {

    private final TransferService transferService;
    private final DailyLimitService dailyLimitService;

    public TransferController(TransferService transferService, DailyLimitService dailyLimitService) {
        this.transferService = transferService;
        this.dailyLimitService = dailyLimitService;
    }

    @PostMapping
    @ApiResponse(responseCode = "201", description = "Transfer completed; Location points to it.",
            headers = @Header(name = IdempotencyHeaders.REPLAYED, description = "true when this is a replay of an earlier response."))
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR, IDEMPOTENCY_KEY_REQUIRED, INVALID_IDEMPOTENCY_KEY")
    @ApiResponse(responseCode = "403", description = "FORBIDDEN: merchants can receive but not send.")
    @ApiResponse(responseCode = "404", description = "PAYEE_NOT_FOUND")
    @ApiResponse(responseCode = "422", description = "INSUFFICIENT_BALANCE, DAILY_LIMIT_EXCEEDED, SELF_TRANSFER, INVALID_DOCUMENT, IDEMPOTENCY_KEY_REUSED")
    @ApiResponse(responseCode = "503", description = "ACCOUNT_BUSY: lock not acquired in 3 s; retry after Retry-After.")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<TransferResponse> transfer(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(required = true, description = "A fresh UUID per operation; resending it replays the first response (ADR 20).")
            @RequestHeader(name = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        IdempotentResult<TransferResponse> result =
                transferService.transfer(UUID.fromString(jwt.getSubject()), idempotencyKey, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(result.response().id()).toUri();
        return ResponseEntity.created(location).headers(IdempotencyHeaders.of(result)).body(result.response());
    }

    @GetMapping("/daily-limit")
    @ApiResponse(responseCode = "200", description = "Today's limit; the day follows the configured time zone (America/Sao_Paulo).")
    public DailyLimitResponse dailyLimit(@AuthenticationPrincipal Jwt jwt) {
        return dailyLimitService.limitOf(UUID.fromString(jwt.getSubject()));
    }

    /** No role check: merchants refund too, and only the payee may reverse (checked in the domain). */
    @PostMapping("/{id}/reversal")
    @ApiResponse(responseCode = "200", description = "Transfer reversed: the money went back to the payer.",
            headers = @Header(name = IdempotencyHeaders.REPLAYED, description = "true when this is a replay of an earlier response."))
    @ApiResponse(responseCode = "400", description = "IDEMPOTENCY_KEY_REQUIRED, INVALID_IDEMPOTENCY_KEY")
    @ApiResponse(responseCode = "403", description = "ONLY_PAYEE_CAN_REVERSE")
    @ApiResponse(responseCode = "404", description = "TRANSFER_NOT_FOUND: also for transfers of other users.")
    @ApiResponse(responseCode = "409", description = "INVALID_TRANSFER_STATUS: already reversed, or not completed.")
    @ApiResponse(responseCode = "422", description = "INSUFFICIENT_BALANCE, REVERSAL_WINDOW_EXPIRED, IDEMPOTENCY_KEY_REUSED")
    @ApiResponse(responseCode = "503", description = "ACCOUNT_BUSY: lock not acquired in 3 s; retry after Retry-After.")
    public ResponseEntity<TransferResponse> reverse(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Parameter(required = true, description = "A fresh UUID per operation; resending it replays the first response (ADR 20).")
            @RequestHeader(name = IdempotencyKey.HEADER, required = false) String idempotencyKey) {
        IdempotentResult<TransferResponse> result =
                transferService.reverse(UUID.fromString(jwt.getSubject()), idempotencyKey, id);
        return ResponseEntity.ok().headers(IdempotencyHeaders.of(result)).body(result.response());
    }

    @GetMapping("/{id}")
    @ApiResponse(responseCode = "200", description = "The transfer.")
    @ApiResponse(responseCode = "404", description = "TRANSFER_NOT_FOUND: also for transfers of other users, so ids cannot be probed.")
    public TransferResponse getTransfer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return transferService.getTransfer(UUID.fromString(jwt.getSubject()), id);
    }
}
