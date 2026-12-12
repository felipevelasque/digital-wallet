package com.felipevelasque.wallet.auth.controller;

import com.felipevelasque.wallet.auth.dto.LoginRequest;
import com.felipevelasque.wallet.auth.dto.RegisterRequest;
import com.felipevelasque.wallet.auth.dto.RegisterResponse;
import com.felipevelasque.wallet.auth.dto.TokenResponse;
import com.felipevelasque.wallet.auth.service.LoginService;
import com.felipevelasque.wallet.auth.service.RegistrationService;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Auth")
@RequestMapping("/api/v1/auth")
@SecurityRequirements
public class AuthController {

    private final RegistrationService registrationService;
    private final LoginService loginService;

    public AuthController(RegistrationService registrationService, LoginService loginService) {
        this.registrationService = registrationService;
        this.loginService = loginService;
    }

    @PostMapping("/register")
    @ApiResponse(responseCode = "201", description = "User and account created.")
    @ApiResponse(responseCode = "409", description = "EMAIL_ALREADY_REGISTERED, DOCUMENT_ALREADY_REGISTERED")
    @ApiResponse(responseCode = "422", description = "INVALID_DOCUMENT: CPF/CNPJ with wrong check digits.")
    @ResponseStatus(HttpStatus.CREATED)
    public RegisterResponse register(@Valid @RequestBody RegisterRequest request) {
        return registrationService.register(request);
    }

    @PostMapping("/login")
    @ApiResponse(responseCode = "200", description = "Access token.")
    @ApiResponse(responseCode = "401", description = "INVALID_CREDENTIALS: same answer for unknown e-mail and wrong password.")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return loginService.login(request);
    }
}
