package com.felipevelasque.wallet.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** Body of {@code POST /api/v1/auth/login}. */
public record LoginRequest(@NotBlank String email, @NotBlank String password) {

    /** Keeps the password out of logs if this object is ever printed. */
    @Override
    public String toString() {
        return "LoginRequest[email=%s]".formatted(email);
    }
}
