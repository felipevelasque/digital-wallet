package com.felipevelasque.wallet.auth.dto;

import com.felipevelasque.wallet.user.domain.UserType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body of {@code POST /api/v1/auth/register}.
 *
 * <p>Bean Validation checks the shape of the input (present, size, e-mail format).
 * The CPF/CNPJ check digits and "customer needs CPF" are business rules and live in the
 * domain ({@code Document}, {@code User}).
 *
 * <p>{@code password} max is 72 because BCrypt only uses the first 72 bytes.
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
