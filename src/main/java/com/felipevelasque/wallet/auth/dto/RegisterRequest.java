package com.felipevelasque.wallet.auth.dto;

import com.felipevelasque.wallet.user.domain.UserType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Only the shape is checked here; check digits and "customer needs a CPF" live in the domain.
 * {@code password} is capped at 72 because BCrypt ignores anything after 72 bytes.
 */
public record RegisterRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 18) String document,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 8, max = 72) String password,
        @NotNull UserType type) {

    /** Keeps the password out of logs if this object is ever printed. */
    @Override
    public String toString() {
        return "RegisterRequest[name=%s, email=%s, type=%s]".formatted(name, email, type);
    }
}
