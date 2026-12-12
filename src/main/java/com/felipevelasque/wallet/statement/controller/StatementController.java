package com.felipevelasque.wallet.statement.controller;

import com.felipevelasque.wallet.statement.dto.StatementResponse;
import com.felipevelasque.wallet.statement.service.StatementService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class StatementController {

    private static final int MAX_PAGE_SIZE = 100;

    private final StatementService statementService;

    public StatementController(StatementService statementService) {
        this.statementService = statementService;
    }

    @GetMapping("/api/v1/accounts/me/statement")
    public StatementResponse statement(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return statementService.statementOf(UUID.fromString(jwt.getSubject()), cursor, size);
    }
}
