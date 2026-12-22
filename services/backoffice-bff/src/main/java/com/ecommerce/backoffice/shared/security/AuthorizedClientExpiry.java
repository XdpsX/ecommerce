package com.ecommerce.backoffice.shared.security;

import java.time.Instant;

import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.core.OAuth2AccessToken;

import com.nimbusds.jwt.JWTParser;

/** Gives Spring's refresh provider the same effective expiry used by the BFF coordinator. */
final class AuthorizedClientExpiry {
    private AuthorizedClientExpiry() {}

    static OAuth2AuthorizedClient withEffectiveExpiry(OAuth2AuthorizedClient client) {
        Instant effectiveExpiry = effectiveExpiry(client);
        if (effectiveExpiry.equals(client.getAccessToken().getExpiresAt())) return client;

        OAuth2AccessToken token = client.getAccessToken();
        return new OAuth2AuthorizedClient(
                client.getClientRegistration(),
                client.getPrincipalName(),
                new OAuth2AccessToken(
                        token.getTokenType(),
                        token.getTokenValue(),
                        token.getIssuedAt(),
                        effectiveExpiry,
                        token.getScopes()),
                client.getRefreshToken());
    }

    static Instant effectiveExpiry(OAuth2AuthorizedClient client) {
        try {
            Instant responseExpiry = client.getAccessToken().getExpiresAt();
            Instant jwtExpiry = JWTParser.parse(client.getAccessToken().getTokenValue())
                    .getJWTClaimsSet()
                    .getExpirationTime()
                    .toInstant();
            Instant effectiveExpiry =
                    responseExpiry == null || jwtExpiry.isBefore(responseExpiry) ? jwtExpiry : responseExpiry;
            return effectiveExpiry;
        } catch (java.text.ParseException | NullPointerException invalidJwt) {
            return Instant.EPOCH;
        }
    }
}
