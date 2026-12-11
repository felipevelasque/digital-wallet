package com.felipevelasque.wallet.transfer.controller;

import com.felipevelasque.wallet.idempotency.IdempotencyHeaders;
import com.felipevelasque.wallet.idempotency.domain.IdempotencyKey;
import com.felipevelasque.wallet.idempotency.service.IdempotentResult;
import com.felipevelasque.wallet.transfer.dto.TransferRequest;
import com.felipevelasque.wallet.transfer.dto.TransferResponse;
import com.felipevelasque.wallet.transfer.service.TransferService;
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
@RequestMapping("/api/v1/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<TransferResponse> transfer(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        IdempotentResult<TransferResponse> result =
                transferService.transfer(UUID.fromString(jwt.getSubject()), idempotencyKey, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(result.response().id()).toUri();
        return ResponseEntity.created(location).headers(IdempotencyHeaders.of(result)).body(result.response());
    }

    @GetMapping("/{id}")
    public TransferResponse getTransfer(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return transferService.getTransfer(UUID.fromString(jwt.getSubject()), id);
    }
}
