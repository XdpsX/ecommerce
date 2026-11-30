package com.ecommerce.backoffice.shared.security;

import java.time.Instant;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.web.server.ServerWebExchange;

import com.nimbusds.jwt.JWTParser;

import reactor.core.publisher.Mono;

/** Gives Spring's refresh provider the same effective expiry used by the BFF coordinator. */
public final class JwtExpiryBoundAuthorizedClientRepository implements ServerOAuth2AuthorizedClientRepository {
    private final ServerOAuth2AuthorizedClientRepository delegate;

    public JwtExpiryBoundAuthorizedClientRepository(ServerOAuth2AuthorizedClientRepository delegate) {
        this.delegate = delegate;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends OAuth2AuthorizedClient> Mono<T> loadAuthorizedClient(
            String clientRegistrationId, Authentication principal, ServerWebExchange exchange) {
        return delegate.<T>loadAuthorizedClient(clientRegistrationId, principal, exchange)
                .map(client -> (T) withEffectiveExpiry(client));
    }

    @Override
    public Mono<Void> saveAuthorizedClient(
            OAuth2AuthorizedClient authorizedClient, Authentication principal, ServerWebExchange exchange) {
        return delegate.saveAuthorizedClient(authorizedClient, principal, exchange);
    }

    @Override
    public Mono<Void> removeAuthorizedClient(
            String clientRegistrationId, Authentication principal, ServerWebExchange exchange) {
        return delegate.removeAuthorizedClient(clientRegistrationId, principal, exchange);
    }

    private OAuth2AuthorizedClient withEffectiveExpiry(OAuth2AuthorizedClient client) {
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
