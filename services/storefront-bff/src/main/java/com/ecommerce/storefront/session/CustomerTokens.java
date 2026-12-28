package com.ecommerce.storefront.session;

import java.time.*;
import java.util.*;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.endpoint.*;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.core.*;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.*;

import com.nimbusds.jwt.JWTParser;

import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import tools.jackson.databind.ObjectMapper;

@Component
public class CustomerTokens {
    // Consume the entire generation before contacting Identity. No crashed or timed-out
    // refresher can expose its old refresh token again, even to another BFF instance.
    private static final RedisScript<Long> SWAP = RedisScript.of("""
        if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
        redis.call('SET', KEYS[1], ARGV[2], 'EX', ARGV[3])
        return 1
        """, Long.class);
    private static final String KEY = "customerTokens";
    private final ReactiveStringRedisTemplate redis;
    private final ReactiveClientRegistrationRepository registrations;
    private final ObjectMapper mapper;
    private final WebClientReactiveRefreshTokenTokenResponseClient refresh =
            new WebClientReactiveRefreshTokenTokenResponseClient();

    CustomerTokens(
            ReactiveStringRedisTemplate redis,
            ReactiveClientRegistrationRepository registrations,
            ObjectMapper mapper) {
        this.redis = redis;
        this.registrations = registrations;
        this.mapper = mapper;
        refresh.setWebClient(WebClient.builder()
                .clientConnector(
                        new ReactorClientHttpConnector(HttpClient.create().disableRetry(true)))
                .build());
    }

    private record Tokens(String subject, String access, String refresh, long expires, String logoutHint) {
        @Override
        public String toString() {
            return "Tokens[redacted]";
        }
    }

    private static Tokens checked(
            String subject, OAuth2AccessToken access, OAuth2RefreshToken refresh, String logoutHint) {
        try {
            var claims = JWTParser.parse(access.getTokenValue()).getJWTClaimsSet();
            long expires = Math.min(
                    claims.getExpirationTime().toInstant().getEpochSecond(),
                    access.getExpiresAt().getEpochSecond());
            if (!subject.equals(claims.getSubject())
                    || !claims.getAudience().contains("storefront-api")
                    || expires <= Instant.now().getEpochSecond()) throw expired();
            if (logoutHint != null) {
                var hint = JWTParser.parse(logoutHint).getJWTClaimsSet();
                if (!subject.equals(hint.getSubject()) || !hint.getAudience().contains("storefront-bff"))
                    throw expired();
            }
            return new Tokens(subject, access.getTokenValue(), refresh.getTokenValue(), expires, logoutHint);
        } catch (java.text.ParseException | NullPointerException error) {
            throw expired();
        }
    }

    public Mono<Void> save(WebSession session, OAuth2AuthorizedClient client) {
        var tokens = checked(client.getPrincipalName(), client.getAccessToken(), client.getRefreshToken(), null);
        String key = "storefront:client:" + UUID.randomUUID();
        return remove(session)
                .then(redis.opsForValue().set(key, mapper.writeValueAsString(tokens), session.getMaxIdleTime()))
                .doOnNext(saved -> session.getAttributes().put(KEY, key))
                .then();
    }

    // Identity replaces the original ID token during refresh. Only use its successor for logout.
    Mono<String> takeLogoutHint(WebSession session, String subject) {
        String key = session.getAttribute(KEY);
        if (key == null) return Mono.empty();
        return redis.opsForValue()
                .getAndDelete(key)
                .filter(value -> !value.startsWith("pending:"))
                .map(value -> mapper.readValue(value, Tokens.class))
                .filter(tokens -> tokens.subject.equals(subject))
                .mapNotNull(Tokens::logoutHint);
    }

    private Mono<Void> remove(WebSession session) {
        String key = session.getAttribute(KEY);
        return key == null ? Mono.empty() : redis.delete(key).then();
    }

    public Mono<String> access(WebSession session, String subject) {
        String key = session.getAttribute(KEY);
        if (key == null) return Mono.error(expired());
        return read(key, subject, session.getMaxIdleTime())
                .timeout(Duration.ofSeconds(6), Mono.error(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE)))
                .onErrorResume(
                        ResponseStatusException.class,
                        error -> error.getStatusCode() == HttpStatus.UNAUTHORIZED
                                ? session.invalidate().then(Mono.error(error))
                                : Mono.error(error));
    }

    private Mono<String> read(String key, String subject, Duration ttl) {
        return redis.opsForValue()
                .get(key)
                .switchIfEmpty(Mono.error(CustomerTokens::expired))
                .flatMap(value -> {
                    if (value.startsWith("pending:"))
                        return Mono.delay(Duration.ofMillis(60)).then(read(key, subject, ttl));
                    Tokens current = mapper.readValue(value, Tokens.class);
                    if (!current.subject.equals(subject)) return Mono.error(expired());
                    if (current.expires > Instant.now().plusSeconds(30).getEpochSecond()) {
                        return swap(key, value, value, ttl)
                                .flatMap(ok -> ok ? Mono.just(current.access) : read(key, subject, ttl));
                    }
                    String marker = "pending:" + UUID.randomUUID();
                    return swap(key, value, marker, Duration.ofSeconds(8)).flatMap(ok -> {
                        if (!ok) return read(key, subject, ttl);
                        return registrations
                                .findByRegistrationId("storefront")
                                .flatMap(client -> refresh.getTokenResponse(new OAuth2RefreshTokenGrantRequest(
                                        client,
                                        new OAuth2AccessToken(
                                                OAuth2AccessToken.TokenType.BEARER,
                                                current.access,
                                                null,
                                                Instant.ofEpochSecond(current.expires)),
                                        new OAuth2RefreshToken(current.refresh, null))))
                                .timeout(Duration.ofSeconds(4))
                                .map(result -> checked(
                                        subject,
                                        result.getAccessToken(),
                                        result.getRefreshToken(),
                                        result.getAdditionalParameters().get("id_token") instanceof String hint
                                                ? hint
                                                : current.logoutHint))
                                .filter(next -> !current.refresh.equals(next.refresh))
                                .flatMap(next -> swap(key, marker, mapper.writeValueAsString(next), ttl)
                                        .filter(Boolean::booleanValue)
                                        .map(ignored -> next.access))
                                .switchIfEmpty(Mono.error(CustomerTokens::expired))
                                .onErrorResume(error -> redis.delete(key).then(Mono.error(expired())));
                    });
                });
    }

    private Mono<Boolean> swap(String key, String previous, String replacement, Duration ttl) {
        return redis.execute(SWAP, List.of(key), previous, replacement, Long.toString(ttl.toSeconds()))
                .single()
                .map(count -> count == 1);
    }

    private static ResponseStatusException expired() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
}
