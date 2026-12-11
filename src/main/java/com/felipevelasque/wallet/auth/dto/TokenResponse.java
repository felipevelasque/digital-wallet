package com.felipevelasque.wallet.auth.dto;

/**
 * An access token, following the shape of an OAuth 2.0 token response.
 *
 * @param accessToken the JWT to send as {@code Authorization: Bearer <token>}
 * @param tokenType   always "Bearer"
 * @param expiresIn   seconds until the token expires
 */
public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
}
