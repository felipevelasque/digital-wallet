package com.felipevelasque.wallet.auth.dto;

/** Same shape as an OAuth 2.0 token response; {@code expiresIn} is in seconds. */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
