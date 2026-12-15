package com.ecommerce.backoffice.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.client.OAuth2AuthorizationContext;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.RefreshTokenReactiveOAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;

import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;

import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class AuthorizedClientExpiryTest {
    private static final Instant NOW = Instant.parse("2026-11-19T00:00:00Z");
    private static final String SUBJECT = "11111111-1111-4111-8111-111111111111";

    @Test
    void jwtExpiryShorterThanResponseExpiryIsPassedToTheRefreshProvider() {
        var client = client(NOW.plusSeconds(29), NOW.plusSeconds(31));
        assertThat(AuthorizedClientExpiry.withEffectiveExpiry(client)
                        .getAccessToken()
                        .getExpiresAt())
                .isEqualTo(NOW.plusSeconds(29));
    }

    @Test
    void responseExpiryEarlierThanJwtExpiryIsRetained() {
        var client = client(NOW.plusSeconds(31), NOW.plusSeconds(29));
        assertThat(AuthorizedClientExpiry.withEffectiveExpiry(client)).isSameAs(client);
    }

    @Test
    void springProviderExchangesAtExactEffectiveExpiryWindowBoundary() {
        var principal = UsernamePasswordAuthenticationToken.authenticated(SUBJECT, "N/A", java.util.List.of());
        var client = client(NOW.plusSeconds(30), NOW.plusSeconds(31));

        var refreshProvider = new RefreshTokenReactiveOAuth2AuthorizedClientProvider();
        refreshProvider.setClockSkew(Duration.ofSeconds(31));
        refreshProvider.setClock(Clock.fixed(NOW, ZoneOffset.UTC));
        refreshProvider.setAccessTokenResponseClient(
                request -> Mono.just(OAuth2AccessTokenResponse.withToken("replacement-access")
                        .tokenType(OAuth2AccessToken.TokenType.BEARER)
                        .expiresIn(300)
                        .refreshToken("replacement-refresh")
                        .scopes(Set.of("openid"))
                        .build()));

        StepVerifier.create(Mono.just(AuthorizedClientExpiry.withEffectiveExpiry(client))
                        .flatMap(loaded ->
                                refreshProvider.authorize(OAuth2AuthorizationContext.withAuthorizedClient(loaded)
                                        .principal(principal)
                                        .build())))
                .assertNext(refreshed ->
                        assertThat(refreshed.getRefreshToken().getTokenValue()).isEqualTo("replacement-refresh"))
                .verifyComplete();
    }

    private OAuth2AuthorizedClient client(Instant jwtExpiry, Instant responseExpiry) {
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
                .expirationTime(Date.from(jwtExpiry))
                .build();
        var token = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                new PlainJWT(claims).serialize(),
                NOW.minusSeconds(10),
                responseExpiry,
                Set.of("openid"));
        return new OAuth2AuthorizedClient(
                registration, SUBJECT, token, new OAuth2RefreshToken("refresh", NOW.minusSeconds(10)));
    }
}
