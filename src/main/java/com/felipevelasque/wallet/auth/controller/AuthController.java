package com.felipevelasque.wallet.auth.controller;

import com.felipevelasque.wallet.auth.dto.LoginRequest;
import com.felipevelasque.wallet.auth.dto.RegisterRequest;
import com.felipevelasque.wallet.auth.dto.RegisterResponse;
import com.felipevelasque.wallet.auth.dto.TokenResponse;
import com.felipevelasque.wallet.auth.service.LoginService;
import com.felipevelasque.wallet.auth.service.RegistrationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thin controller: receives HTTP, validates the shape of the input ({@code @Valid}),
 * delegates to the service and returns. No business rules here.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final RegistrationService registrationService;
    private final LoginService loginService;

    public AuthController(RegistrationService registrationService, LoginService loginService) {
        this.registrationService = registrationService;
        this.loginService = loginService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        return registrationService.register(request);
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return loginService.login(request);
    }
}
