package com.felipevelasque.wallet.statement.controller;

import com.felipevelasque.wallet.statement.dto.StatementResponse;
import com.felipevelasque.wallet.statement.service.StatementService;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Accounts")
public class StatementController {

    private static final int MAX_PAGE_SIZE = 100;

    private final StatementService statementService;

    public StatementController(StatementService statementService) {
        this.statementService = statementService;
    }

    @GetMapping("/api/v1/accounts/me/statement")
    @ApiResponse(responseCode = "200", description = "Entries newest first; nextCursor is null on the last page.")
    @ApiResponse(responseCode = "400", description = "VALIDATION_ERROR (size outside 1..100), INVALID_CURSOR")
    public StatementResponse statement(
            @AuthenticationPrincipal Jwt jwt,
            @Parameter(description = "The nextCursor of the previous page; omit for the newest entries.")
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size) {
        return statementService.statementOf(UUID.fromString(jwt.getSubject()), cursor, size);
    }
}
