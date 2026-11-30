package com.ecommerce.backoffice.shared.security;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.filter.reactive.ServerWebExchangeContextFilter;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

/** Coordinates session-owned token refreshes before either session checks or TokenRelay use a token. */
public final class RefreshAwareAuthorizedClientManager implements ReactiveOAuth2AuthorizedClientManager {
    private static final Duration REFRESH_WINDOW = Duration.ofSeconds(30);
    private static final Duration REMOTE_TIMEOUT = Duration.ofSeconds(8);
    private static final Duration WAIT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(50);
    private final ReactiveOAuth2AuthorizedClientManager refreshManager;
    private final SessionAuthorizedClientRepository clients;
    private final Clock clock;

    public RefreshAwareAuthorizedClientManager(
            ReactiveOAuth2AuthorizedClientManager refreshManager,
            SessionAuthorizedClientRepository clients,
            Clock clock) {
        this.refreshManager = refreshManager;
        this.clients = clients;
        this.clock = clock;
    }

    @Override
    public Mono<OAuth2AuthorizedClient> authorize(OAuth2AuthorizeRequest request) {
        return Mono.deferContextual(context -> {
            ServerWebExchange exchange = request.getAttribute(ServerWebExchange.class.getName());
            if (exchange == null)
                exchange = ServerWebExchangeContextFilter.getExchange(context).orElse(null);
            if (exchange == null) return Mono.error(new RefreshUnavailableException());
            return authorize(request.getPrincipal(), exchange);
        });
    }

    private Mono<OAuth2AuthorizedClient> authorize(Authentication principal, ServerWebExchange exchange) {
        if (principal == null || !principal.isAuthenticated())
            return Mono.error(new ReauthenticationRequiredException());
        return exchange.getSession()
                .flatMap(
                        session -> clients.<OAuth2AuthorizedClient>loadAuthorizedClient("identity", principal, exchange)
                                .switchIfEmpty(Mono.error(new ReauthenticationRequiredException()))
                                .then(clients.loadState(session.getId(), "identity", principal))
                                .switchIfEmpty(Mono.error(new ReauthenticationRequiredException()))
                                .flatMap(state -> authorizeState(principal, exchange, session.getId(), state)))
                .onErrorMap(
                        SessionAuthorizedClientRepository.RevokedSessionException.class,
                        error -> new ReauthenticationRequiredException())
                .onErrorMap(error ->
                        error instanceof ReauthenticationRequiredException ? error : new RefreshUnavailableException());
    }

    private Mono<OAuth2AuthorizedClient> authorizeState(
            Authentication principal,
            ServerWebExchange exchange,
            String sessionId,
            SessionAuthorizedClientRepository.AuthorizedClientState state) {
        Instant usableUntil = usableUntil(state.client());
        Instant now = clock.instant();
        if (usableUntil.isAfter(now.plus(REFRESH_WINDOW))) return Mono.just(state.client());
        if (state.client().getRefreshToken() == null) {
            return usableUntil.isAfter(now)
                    ? Mono.just(state.client())
                    : Mono.error(new ReauthenticationRequiredException());
        }
        return refreshOrJoin(principal, exchange, sessionId, state, usableUntil);
    }

    private Mono<OAuth2AuthorizedClient> refreshOrJoin(
            Authentication principal,
            ServerWebExchange exchange,
            String sessionId,
            SessionAuthorizedClientRepository.AuthorizedClientState state,
            Instant usableUntil) {
        String owner = UUID.randomUUID().toString();
        return clients.acquireRefresh(sessionId, state.generation(), owner)
                .switchIfEmpty(Mono.error(new RefreshUnavailableException()))
                .flatMap(result -> switch (result.intValue()) {
                    case 1 -> refresh(principal, exchange, sessionId, state, owner);
                    case 2 ->
                        loadCurrentState(principal, exchange, sessionId)
                                .flatMap(current -> authorizeState(principal, exchange, sessionId, current));
                    case 3 ->
                        awaitWinner(principal, exchange, sessionId, state.generation())
                                .onErrorResume(
                                        RefreshUnavailableException.class,
                                        ignored -> stillUsable(state.client(), usableUntil));
                    case 4 -> stillUsable(state.client(), usableUntil);
                    case -2 -> invalidateStaleGeneration(exchange, sessionId, state.generation());
                    case -1 -> Mono.error(new ReauthenticationRequiredException());
                    default -> Mono.error(new ReauthenticationRequiredException());
                });
    }

    private Mono<OAuth2AuthorizedClient> refresh(
            Authentication principal,
            ServerWebExchange exchange,
            String sessionId,
            SessionAuthorizedClientRepository.AuthorizedClientState state,
            String owner) {
        exchange.getAttributes().put(SessionAuthorizedClientRepository.REFRESH_OWNER_ATTRIBUTE, owner);
        exchange.getAttributes()
                .put(SessionAuthorizedClientRepository.REFRESH_GENERATION_ATTRIBUTE, state.generation());
        OAuth2AuthorizeRequest refreshRequest = OAuth2AuthorizeRequest.withClientRegistrationId("identity")
                .principal(principal)
                .attribute(ServerWebExchange.class.getName(), exchange)
                .build();
        return refreshManager
                .authorize(refreshRequest)
                .timeout(REMOTE_TIMEOUT)
                .switchIfEmpty(Mono.error(new RefreshUnavailableException()))
                .flatMap(refreshed -> {
                    if (!isValidReplacement(refreshed, principal)
                            || state.client()
                                    .getRefreshToken()
                                    .getTokenValue()
                                    .equals(refreshed.getRefreshToken().getTokenValue())) {
                        return invalidateAndRequireLogin(exchange, sessionId);
                    }
                    return loadWinningGeneration(principal, exchange, sessionId, state, refreshed);
                })
                .onErrorResume(error -> handleRefreshFailure(error, exchange, sessionId, state, owner, principal))
                .doFinally(signal -> {
                    exchange.getAttributes().remove(SessionAuthorizedClientRepository.REFRESH_OWNER_ATTRIBUTE);
                    exchange.getAttributes().remove(SessionAuthorizedClientRepository.REFRESH_GENERATION_ATTRIBUTE);
                    clients.releaseRefresh(sessionId, owner).subscribe();
                });
    }

    private Mono<OAuth2AuthorizedClient> loadWinningGeneration(
            Authentication principal,
            ServerWebExchange exchange,
            String sessionId,
            SessionAuthorizedClientRepository.AuthorizedClientState previous,
            OAuth2AuthorizedClient refreshed) {
        return loadCurrentState(principal, exchange, sessionId).flatMap(current -> {
            if (current.generation() <= previous.generation()
                    || !isValidReplacement(current.client(), principal)
                    || !refreshed
                            .getRefreshToken()
                            .getTokenValue()
                            .equals(current.client().getRefreshToken().getTokenValue()))
                return Mono.error(new RefreshUnavailableException());
            return Mono.just(current.client());
        });
    }

    private Mono<SessionAuthorizedClientRepository.AuthorizedClientState> loadCurrentState(
            Authentication principal, ServerWebExchange exchange, String sessionId) {
        return clients.loadState(sessionId, "identity", principal)
                .switchIfEmpty(Mono.error(new ReauthenticationRequiredException()));
    }

    private Mono<OAuth2AuthorizedClient> invalidateStaleGeneration(
            ServerWebExchange exchange, String sessionId, long generation) {
        return clients.invalidateGeneration(sessionId, generation, null)
                .flatMap(invalidated -> invalidated
                        ? invalidateBrowserSession(exchange)
                        : Mono.error(new RefreshUnavailableException()));
    }

    private Mono<OAuth2AuthorizedClient> awaitWinner(
            Authentication principal, ServerWebExchange exchange, String sessionId, long generation) {
        return Mono.defer(() -> loadCurrentState(principal, exchange, sessionId).flatMap(current -> {
                    if (current.generation() > generation)
                        return authorizeState(principal, exchange, sessionId, current);
                    return Mono.delay(POLL_INTERVAL).then(awaitWinner(principal, exchange, sessionId, generation));
                }))
                .timeout(WAIT_TIMEOUT)
                .onErrorMap(error -> new RefreshUnavailableException());
    }

    private Mono<OAuth2AuthorizedClient> handleRefreshFailure(
            Throwable error,
            ServerWebExchange exchange,
            String sessionId,
            SessionAuthorizedClientRepository.AuthorizedClientState previous,
            String owner,
            Authentication principal) {
        if (error instanceof ReauthenticationRequiredException) return Mono.error(error);
        if (isInvalidGrant(error)) return invalidateGenerationAndRequireLogin(exchange, sessionId, previous, owner);
        return loadCurrentState(principal, exchange, sessionId)
                .flatMap(current -> {
                    if (current.generation() > previous.generation()
                            && !current.client()
                                    .getRefreshToken()
                                    .getTokenValue()
                                    .equals(previous.client().getRefreshToken().getTokenValue())
                            && isValidReplacement(
                                    current.client(), previous.client().getPrincipalName()))
                        return Mono.just(current.client());
                    if (isKnownSafeConnectionFailure(error))
                        return clients.releaseAfterSafeFailure(sessionId, previous.generation(), owner)
                                .flatMap(released -> released
                                        ? stillUsable(previous.client(), usableUntil(previous.client()))
                                        : Mono.error(new RefreshUnavailableException()));
                    return invalidateGenerationAndRequireLogin(exchange, sessionId, previous, owner);
                })
                .switchIfEmpty(Mono.error(new ReauthenticationRequiredException()))
                .onErrorResume(errorDuringRecovery -> {
                    if (errorDuringRecovery instanceof ReauthenticationRequiredException
                            || errorDuringRecovery instanceof RefreshUnavailableException)
                        return Mono.error(errorDuringRecovery);
                    if (errorDuringRecovery instanceof SessionAuthorizedClientRepository.RevokedSessionException)
                        return Mono.error(new ReauthenticationRequiredException());
                    return Mono.error(new RefreshUnavailableException());
                });
    }

    private Mono<OAuth2AuthorizedClient> invalidateGenerationAndRequireLogin(
            ServerWebExchange exchange,
            String sessionId,
            SessionAuthorizedClientRepository.AuthorizedClientState state,
            String owner) {
        return clients.invalidateGeneration(sessionId, state.generation(), owner)
                .flatMap(invalidated -> invalidated
                        ? invalidateBrowserSession(exchange)
                        : Mono.error(new RefreshUnavailableException()));
    }

    private Mono<OAuth2AuthorizedClient> invalidateBrowserSession(ServerWebExchange exchange) {
        return exchange.getSession()
                .flatMap(session -> session.invalidate())
                .then(Mono.error(new ReauthenticationRequiredException()));
    }

    private boolean isKnownSafeConnectionFailure(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof UnknownHostException
                    || current instanceof ConnectException
                    || current instanceof NoRouteToHostException
                    || current instanceof SSLHandshakeException
                    || current instanceof SSLPeerUnverifiedException
                    || current.getClass().getName().endsWith("ConnectTimeoutException")) return true;
            current = current.getCause();
        }
        return false;
    }

    private Mono<OAuth2AuthorizedClient> invalidateAndRequireLogin(ServerWebExchange exchange, String sessionId) {
        return clients.invalidateSession(sessionId)
                .then(exchange.getSession().flatMap(session -> session.invalidate()))
                .then(Mono.error(new ReauthenticationRequiredException()));
    }

    private Mono<OAuth2AuthorizedClient> stillUsable(OAuth2AuthorizedClient client, Instant usableUntil) {
        if (usableUntil.isAfter(clock.instant())) return Mono.just(client);
        return Mono.error(new RefreshUnavailableException());
    }

    private boolean isInvalidGrant(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof OAuth2AuthorizationException oauthError
                    && "invalid_grant".equals(oauthError.getError().getErrorCode())) return true;
            current = current.getCause();
        }
        return false;
    }

    private boolean isValidReplacement(OAuth2AuthorizedClient client, Authentication principal) {
        return isValidReplacement(client, principal.getName());
    }

    private boolean isValidReplacement(OAuth2AuthorizedClient client, String principalName) {
        return "identity".equals(client.getClientRegistration().getRegistrationId())
                && principalName.equals(client.getPrincipalName())
                && client.getRefreshToken() != null
                && usableUntil(client).isAfter(clock.instant());
    }

    private Instant usableUntil(OAuth2AuthorizedClient client) {
        return JwtExpiryBoundAuthorizedClientRepository.effectiveExpiry(client);
    }

    public static final class ReauthenticationRequiredException extends RuntimeException {
        public ReauthenticationRequiredException() {
            super("The BFF session must authenticate again.");
        }
    }

    public static final class RefreshUnavailableException extends RuntimeException {
        public RefreshUnavailableException() {
            super("The BFF session could not safely refresh its authorized client.");
        }
    }
}
