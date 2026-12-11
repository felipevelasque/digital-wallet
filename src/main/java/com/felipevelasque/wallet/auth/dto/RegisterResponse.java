package com.felipevelasque.wallet.auth.dto;

import com.felipevelasque.wallet.user.domain.UserType;
import java.time.Instant;
import java.util.UUID;

public record RegisterResponse(
        UUID userId,
        UUID accountId,
        String name,
        String email,
        UserType type,
        Instant createdAt) {
}
