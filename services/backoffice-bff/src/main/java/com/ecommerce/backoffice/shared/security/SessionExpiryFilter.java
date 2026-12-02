package com.ecommerce.backoffice.shared.security;

import java.time.Clock;
import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import com.ecommerce.backoffice.shared.error.ApiProblems;
import com.nimbusds.jwt.JWTParser;

import reactor.core.publisher.Mono;

public final class SessionExpiryFilter implements WebFilter {
    private final ReactiveOAuth2AuthorizedClientManager authorizedClients;
    private final SessionAuthorizedClientRepository clientRepository;
    private final ApiProblems problems;
    private final Clock clock;

    public SessionExpiryFilter(
            ReactiveOAuth2AuthorizedClientManager authorizedClients,
            SessionAuthorizedClientRepository clientRepository,
            ApiProblems problems,
            Clock clock) {
        this.authorizedClients = authorizedClients;
        this.clientRepository = clientRepository;
        this.problems = problems;
        this.clock = clock;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (!path.equals("/bff/session") && !path.startsWith("/api/")) return chain.filter(exchange);
        return exchange.getPrincipal()
                .ofType(OAuth2AuthenticationToken.class)
                .flatMap(authentication -> {
                    OAuth2AuthorizeRequest request = OAuth2AuthorizeRequest.withClientRegistrationId("identity")
                            .principal(authentication)
                            .attribute(ServerWebExchange.class.getName(), exchange)
                            .build();
                    return authorizedClients
                            .authorize(request)
                            .filter(client -> usableUntil(client).isAfter(clock.instant()))
                            .flatMap(ignored -> chain.filter(exchange).thenReturn(true))
                            .defaultIfEmpty(false);
                })
                .defaultIfEmpty(false)
                .flatMap(authorized -> authorized ? Mono.empty() : unauthenticated(exchange))
                .onErrorResume(
                        RefreshAwareAuthorizedClientManager.ReauthenticationRequiredException.class,
                        error -> unauthenticated(exchange))
                .onErrorResume(
                        RefreshAwareAuthorizedClientManager.RefreshUnavailableException.class,
                        error -> problems.write(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE"))
                .onErrorResume(
                        SessionAuthorizedClientRepository.AmbiguousRefreshException.class,
                        error -> problems.write(exchange, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE"));
    }

    private Mono<Void> unauthenticated(ServerWebExchange exchange) {
        return exchange.getSession()
                .flatMap(session ->
                        clientRepository.invalidateSession(session.getId()).then(session.invalidate()))
                .then(problems.write(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED"));
    }

    private Instant usableUntil(OAuth2AuthorizedClient client) {
        try {
            Instant responseExpiry = client.getAccessToken().getExpiresAt();
            Instant jwtExpiry = JWTParser.parse(client.getAccessToken().getTokenValue())
                    .getJWTClaimsSet()
                    .getExpirationTime()
                    .toInstant();
            return responseExpiry == null || jwtExpiry.isBefore(responseExpiry) ? jwtExpiry : responseExpiry;
        } catch (java.text.ParseException | NullPointerException invalid) {
            return Instant.EPOCH;
        }
    }
}
