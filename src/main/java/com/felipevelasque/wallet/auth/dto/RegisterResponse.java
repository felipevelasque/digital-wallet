package com.felipevelasque.wallet.auth.dto;

import com.felipevelasque.wallet.user.domain.UserType;
import java.time.Instant;
import java.util.UUID;

/** What the client gets back after registering. Never includes the password hash. */
public record RegisterResponse(
        UUID userId,
        UUID accountId,
        String name,
        String email,
        UserType type,
        Instant createdAt) {
}
