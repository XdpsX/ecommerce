package com.ecommerce.backoffice.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.ConnectException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Set;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;

import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

@ExtendWith(MockitoExtension.class)
class RefreshAwareAuthorizedClientManagerTest {
    private static final Instant NOW = Instant.parse("2026-11-19T00:00:00Z");
    private static final String SUBJECT = "11111111-1111-4111-8111-111111111111";

    @Mock
    private ReactiveOAuth2AuthorizedClientManager refreshManager;

    @Mock
    private SessionAuthorizedClientRepository clients;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private RefreshAwareAuthorizedClientManager manager;
    private Authentication principal;
    private MockServerWebExchange exchange;
    private String sessionId;

    @BeforeEach
    void setUp() {
        manager = new RefreshAwareAuthorizedClientManager(refreshManager, clients, clock);
        principal = UsernamePasswordAuthenticationToken.authenticated(SUBJECT, "N/A", java.util.List.of());
        exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/bff/session").build());
        sessionId = exchange.getSession().block().getId();
        lenient().when(clients.releaseRefresh(anyString(), anyString())).thenReturn(Mono.empty());
    }

    @Test
    void aDefiniteConnectionFailureUsesBoundedCooldownAndKeepsAStillValidToken() {
        OAuth2AuthorizedClient client = client("old-access", "old-refresh", NOW.plusSeconds(20));
        var state = new SessionAuthorizedClientRepository.AuthorizedClientState(client, 7);
        when(clients.loadAuthorizedClient("identity", principal, exchange)).thenReturn(Mono.just(client));
        when(clients.loadState(sessionId, "identity", principal)).thenReturn(Mono.just(state));
        when(clients.acquireRefresh(eq(sessionId), eq(7L), anyString())).thenReturn(Mono.just(1L));
        when(refreshManager.authorize(any())).thenReturn(Mono.error(new ConnectException("refused")));
        when(clients.releaseAfterSafeFailure(eq(sessionId), eq(7L), anyString()))
                .thenReturn(Mono.just(true));

        StepVerifier.create(manager.authorize(request()))
                .assertNext(result -> assertThat(result).isSameAs(client))
                .verifyComplete();

        verify(clients).releaseAfterSafeFailure(eq(sessionId), eq(7L), anyString());
        verify(refreshManager).authorize(argThat(refreshRequest -> {
            var supplied = refreshRequest.getAuthorizedClient();
            return supplied != null
                    && supplied.getRefreshToken().equals(client.getRefreshToken())
                    && supplied.getAccessToken().getExpiresAt().equals(AuthorizedClientExpiry.effectiveExpiry(client));
        }));
        verify(clients, never()).invalidateGeneration(anyString(), anyLong(), any());
    }

    @Test
    void anAmbiguousLostResponseFencesTheGenerationAndRequiresAuthentication() {
        OAuth2AuthorizedClient client = client("old-access", "old-refresh", NOW.minusSeconds(1));
        var state = new SessionAuthorizedClientRepository.AuthorizedClientState(client, 4);
        when(clients.loadAuthorizedClient("identity", principal, exchange)).thenReturn(Mono.just(client));
        when(clients.loadState(sessionId, "identity", principal))
                .thenReturn(Mono.just(state))
                .thenReturn(Mono.just(state));
        when(clients.acquireRefresh(eq(sessionId), eq(4L), anyString())).thenReturn(Mono.just(1L));
        when(refreshManager.authorize(any())).thenReturn(Mono.error(new TimeoutException("response lost")));
        when(clients.invalidateGeneration(eq(sessionId), eq(4L), anyString())).thenReturn(Mono.just(true));

        StepVerifier.create(manager.authorize(request()))
                .expectError(RefreshAwareAuthorizedClientManager.ReauthenticationRequiredException.class)
                .verify();

        verify(clients).invalidateGeneration(eq(sessionId), eq(4L), anyString());
        verify(clients, never()).releaseAfterSafeFailure(anyString(), anyLong(), anyString());
    }

    @Test
    void aKnownSafeFailureWithAnExpiredTokenReturnsUnavailableAndAllowsCooldownRecovery() {
        OAuth2AuthorizedClient client = client("old-access", "old-refresh", NOW.minusSeconds(1));
        var state = new SessionAuthorizedClientRepository.AuthorizedClientState(client, 9);
        when(clients.loadAuthorizedClient("identity", principal, exchange)).thenReturn(Mono.just(client));
        when(clients.loadState(sessionId, "identity", principal))
                .thenReturn(Mono.just(state))
                .thenReturn(Mono.just(state));
        when(clients.acquireRefresh(eq(sessionId), eq(9L), anyString())).thenReturn(Mono.just(1L));
        when(refreshManager.authorize(any())).thenReturn(Mono.error(new ConnectException("refused")));
        when(clients.releaseAfterSafeFailure(eq(sessionId), eq(9L), anyString()))
                .thenReturn(Mono.just(true));

        StepVerifier.create(manager.authorize(request()))
                .expectError(RefreshAwareAuthorizedClientManager.RefreshUnavailableException.class)
                .verify();

        verify(clients).releaseAfterSafeFailure(eq(sessionId), eq(9L), anyString());
        verify(clients, never()).invalidateGeneration(anyString(), anyLong(), any());
    }

    @Test
    void aStaleSnapshotAfterAnotherCoordinatorRotatesUsesTheCurrentGeneration() {
        OAuth2AuthorizedClient oldClient = client("old-access", "old-refresh", NOW.plusSeconds(10));
        OAuth2AuthorizedClient winner = client("new-access", "new-refresh", NOW.plusSeconds(300));
        var oldState = new SessionAuthorizedClientRepository.AuthorizedClientState(oldClient, 11);
        var currentState = new SessionAuthorizedClientRepository.AuthorizedClientState(winner, 12);
        when(clients.loadAuthorizedClient("identity", principal, exchange)).thenReturn(Mono.just(oldClient));
        when(clients.loadState(sessionId, "identity", principal))
                .thenReturn(Mono.just(oldState))
                .thenReturn(Mono.just(currentState));
        when(clients.acquireRefresh(eq(sessionId), eq(11L), anyString())).thenReturn(Mono.just(2L));

        StepVerifier.create(manager.authorize(request()))
                .assertNext(result -> assertThat(result).isSameAs(winner))
                .verifyComplete();

        verify(refreshManager, never()).authorize(any());
    }

    @Test
    void anExpiredOwnerLeaseInvalidatesTheUnresolvedGenerationInsteadOfReplayingIt() {
        OAuth2AuthorizedClient client = client("old-access", "old-refresh", NOW.minusSeconds(1));
        var state = new SessionAuthorizedClientRepository.AuthorizedClientState(client, 15);
        when(clients.loadAuthorizedClient("identity", principal, exchange)).thenReturn(Mono.just(client));
        when(clients.loadState(sessionId, "identity", principal)).thenReturn(Mono.just(state));
        when(clients.acquireRefresh(eq(sessionId), eq(15L), anyString())).thenReturn(Mono.just(-2L));
        when(clients.invalidateGeneration(sessionId, 15, null)).thenReturn(Mono.just(true));

        StepVerifier.create(manager.authorize(request()))
                .expectError(RefreshAwareAuthorizedClientManager.ReauthenticationRequiredException.class)
                .verify();

        verify(refreshManager, never()).authorize(any());
        verify(clients).invalidateGeneration(sessionId, 15, null);
    }

    @Test
    void exactRefreshWindowBoundaryStartsRefreshInsteadOfAcceptingAProviderNoOp() {
        OAuth2AuthorizedClient client = client("old-access", "old-refresh", NOW.plusSeconds(30));
        var state = new SessionAuthorizedClientRepository.AuthorizedClientState(client, 16);
        when(clients.loadAuthorizedClient("identity", principal, exchange)).thenReturn(Mono.just(client));
        when(clients.loadState(sessionId, "identity", principal))
                .thenReturn(Mono.just(state))
                .thenReturn(Mono.just(state));
        when(clients.acquireRefresh(eq(sessionId), eq(16L), anyString())).thenReturn(Mono.just(1L));
        when(refreshManager.authorize(any())).thenReturn(Mono.error(new TimeoutException("response lost")));
        when(clients.invalidateGeneration(eq(sessionId), eq(16L), anyString())).thenReturn(Mono.just(true));

        StepVerifier.create(manager.authorize(request()))
                .expectError(RefreshAwareAuthorizedClientManager.ReauthenticationRequiredException.class)
                .verify();

        verify(refreshManager).authorize(any());
    }

    private OAuth2AuthorizeRequest request() {
        return OAuth2AuthorizeRequest.withClientRegistrationId("identity")
                .principal(principal)
                .attribute(org.springframework.web.server.ServerWebExchange.class.getName(), exchange)
                .build();
    }

    private OAuth2AuthorizedClient client(String token, String refresh, Instant expiry) {
        var registration = ClientRegistration.withRegistrationId("identity")
                .clientId("backoffice-bff")
                .clientSecret("test")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .authorizationUri("http://identity.test/oauth2/authorize")
                .tokenUri("http://identity.test/oauth2/token")
                .userInfoUri("http://identity.test/userinfo")
                .userNameAttributeName("sub")
                .clientName("Identity")
                .scope("openid")
                .build();
        var claims = new JWTClaimsSet.Builder()
                .subject(SUBJECT)
                .expirationTime(Date.from(expiry))
                .build();
        var accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                new PlainJWT(claims).serialize(),
                NOW.minus(Duration.ofMinutes(5)),
                expiry,
                Set.of("openid"));
        var refreshToken = new OAuth2RefreshToken(refresh, NOW.minus(Duration.ofMinutes(5)));
        return new OAuth2AuthorizedClient(registration, SUBJECT, accessToken, refreshToken);
    }
}
