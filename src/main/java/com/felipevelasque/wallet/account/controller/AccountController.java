package com.felipevelasque.wallet.account.controller;

import com.felipevelasque.wallet.account.dto.AccountResponse;
import com.felipevelasque.wallet.account.service.AccountService;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    /**
     * "/me" instead of "/{id}": the user is taken from the token, never from the URL,
     * so nobody can read another person's account by changing an id (IDOR).
     */
    @GetMapping("/me")
    public AccountResponse myAccount(@AuthenticationPrincipal Jwt jwt) {
        return accountService.getAccountOf(UUID.fromString(jwt.getSubject()));
    }
}
