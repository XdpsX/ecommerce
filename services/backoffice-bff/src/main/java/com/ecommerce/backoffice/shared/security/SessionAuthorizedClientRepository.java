package com.ecommerce.backoffice.shared.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** Stores the current authorized-client generation separately from stale WebSession snapshots. */
public final class SessionAuthorizedClientRepository implements ServerOAuth2AuthorizedClientRepository {
    static final String REFRESH_OWNER_ATTRIBUTE = SessionAuthorizedClientRepository.class.getName() + ".owner";
    static final String REFRESH_GENERATION_ATTRIBUTE =
            SessionAuthorizedClientRepository.class.getName() + ".generation";
    static final Duration SESSION_TTL = Duration.ofMinutes(30);
    private static final String PREFIX = "backoffice:authorized-client:";
    private static final DefaultRedisScript<String> LOAD_STATE = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[5]) == 1 then return cjson.encode({status='revoked'}) end
            local client = redis.call('GET', KEYS[1])
            local generation = redis.call('GET', KEYS[2])
            if not client or not generation then return cjson.encode({status='missing'}) end
            redis.call('PEXPIRE', KEYS[1], ARGV[1])
            redis.call('PEXPIRE', KEYS[2], ARGV[1])
            if redis.call('EXISTS', KEYS[4]) == 1 then redis.call('PEXPIRE', KEYS[4], ARGV[1]) end
            return cjson.encode({status='ready', client=client, generation=generation})
            """, String.class);
    private static final DefaultRedisScript<Long> SAVE = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[5]) == 1 then return 0 end
            local owner = ARGV[1]
            if owner ~= '' then
              if redis.call('GET', KEYS[3]) ~= owner then return 0 end
              if redis.call('GET', KEYS[2]) ~= ARGV[2] then return 0 end
              if redis.call('GET', KEYS[4]) ~= ARGV[2] then return 0 end
            end
            redis.call('SET', KEYS[1], ARGV[3], 'PX', ARGV[4])
            local generation = redis.call('INCR', KEYS[2])
            redis.call('PEXPIRE', KEYS[2], ARGV[4])
            redis.call('DEL', KEYS[4], KEYS[6])
            if owner ~= '' then redis.call('DEL', KEYS[3]) end
            return generation
            """, Long.class);
    private static final DefaultRedisScript<Long> ACQUIRE = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[5]) == 1 then return -1 end
            local generation = redis.call('GET', KEYS[2])
            if not generation then return 0 end
            if generation ~= ARGV[2] then return 2 end
            if redis.call('GET', KEYS[6]) == ARGV[2] then return 4 end
            if redis.call('EXISTS', KEYS[4]) == 1 then
              if redis.call('EXISTS', KEYS[3]) == 1 then return 3 end
              return -2
            end
            local acquired = redis.call('SET', KEYS[3], ARGV[1], 'NX', 'PX', ARGV[3])
            if not acquired then return 3 end
            redis.call('SET', KEYS[4], ARGV[2], 'PX', ARGV[4])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> RELEASE_SAFE_FAILURE = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[5]) == 1 then return 0 end
            if redis.call('GET', KEYS[2]) ~= ARGV[2] then return 0 end
            if redis.call('GET', KEYS[4]) ~= ARGV[2] then return 0 end
            local owner = redis.call('GET', KEYS[3])
            if owner and owner ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[6], ARGV[2], 'PX', ARGV[3])
            redis.call('DEL', KEYS[3], KEYS[4])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> INVALIDATE_GENERATION = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[5]) == 1 then return 1 end
            if redis.call('GET', KEYS[2]) ~= ARGV[2] then return 0 end
            if redis.call('GET', KEYS[4]) ~= ARGV[2] then return 0 end
            local owner = redis.call('GET', KEYS[3])
            if owner and owner ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[5], '1', 'PX', ARGV[3])
            redis.call('DEL', KEYS[1], KEYS[2], KEYS[3], KEYS[4], KEYS[6])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> SAVE_INITIAL = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[5]) == 1 then return 0 end
            if redis.call('EXISTS', KEYS[1]) == 1 then return 2 end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            redis.call('SET', KEYS[2], '1', 'PX', ARGV[2])
            redis.call('DEL', KEYS[3], KEYS[4], KEYS[6])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> REVOKE = new DefaultRedisScript<>("""
            redis.call('SET', KEYS[5], '1', 'PX', ARGV[1])
            redis.call('DEL', KEYS[1], KEYS[2], KEYS[3], KEYS[4], KEYS[6])
            return 1
            """, Long.class);

    private final ServerOAuth2AuthorizedClientRepository webSessionRepository;
    private final ReactiveClientRegistrationRepository registrations;
    private final ReactiveStringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public SessionAuthorizedClientRepository(
            ReactiveClientRegistrationRepository registrations,
            ReactiveStringRedisTemplate redis,
            ObjectMapper objectMapper) {
        this.webSessionRepository =
                new org.springframework.security.oauth2.client.web.server
                        .WebSessionServerOAuth2AuthorizedClientRepository();
        this.registrations = registrations;
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends OAuth2AuthorizedClient> Mono<T> loadAuthorizedClient(
            String clientRegistrationId, Authentication principal, ServerWebExchange exchange) {
        if (!"identity".equals(clientRegistrationId))
            return webSessionRepository.loadAuthorizedClient(clientRegistrationId, principal, exchange);
        return exchange.getSession()
                .flatMap(session -> loadState(session.getId(), clientRegistrationId, principal)
                        .map(AuthorizedClientState::client)
                        .switchIfEmpty(webSessionRepository
                                .<OAuth2AuthorizedClient>loadAuthorizedClient(clientRegistrationId, principal, exchange)
                                .flatMap(client ->
                                        cacheLegacy(session.getId(), client).thenReturn(client)))
                        .cast((Class<T>) OAuth2AuthorizedClient.class));
    }

    @Override
    public Mono<Void> saveAuthorizedClient(
            OAuth2AuthorizedClient authorizedClient, Authentication principal, ServerWebExchange exchange) {
        if (!"identity".equals(authorizedClient.getClientRegistration().getRegistrationId()))
            return webSessionRepository.saveAuthorizedClient(authorizedClient, principal, exchange);
        return exchange.getSession().flatMap(session -> {
            String owner = exchange.getAttribute(REFRESH_OWNER_ATTRIBUTE);
            Long expectedGeneration = exchange.getAttribute(REFRESH_GENERATION_ATTRIBUTE);
            return encode(authorizedClient).flatMap(json -> {
                Mono<Long> saved;
                if (owner == null || expectedGeneration == null) {
                    saved = redis.execute(
                                    SAVE,
                                    keys(session.getId()).all(),
                                    "",
                                    "",
                                    json,
                                    String.valueOf(SESSION_TTL.toMillis()))
                            .next();
                } else {
                    saved = redis.execute(
                                    SAVE,
                                    keys(session.getId()).all(),
                                    owner,
                                    String.valueOf(expectedGeneration),
                                    json,
                                    String.valueOf(SESSION_TTL.toMillis()))
                            .next();
                }
                return saved.flatMap(generation -> {
                            if (generation == null || generation == 0)
                                return Mono.error(new AmbiguousRefreshException());
                            // Redis is authoritative after login. Avoid writing this request's
                            // stale WebSession snapshot during refresh and replacing unrelated
                            // concurrent session attributes.
                            if (owner != null) return Mono.empty();
                            return webSessionRepository.saveAuthorizedClient(authorizedClient, principal, exchange);
                        })
                        .then();
            });
        });
    }

    @Override
    public Mono<Void> removeAuthorizedClient(
            String clientRegistrationId, Authentication principal, ServerWebExchange exchange) {
        if (!"identity".equals(clientRegistrationId))
            return webSessionRepository.removeAuthorizedClient(clientRegistrationId, principal, exchange);
        return exchange.getSession()
                .flatMap(session -> revoke(session.getId())
                        .then(webSessionRepository.removeAuthorizedClient(clientRegistrationId, principal, exchange)));
    }

    public Mono<AuthorizedClientState> loadState(
            String sessionId, String clientRegistrationId, Authentication principal) {
        Keys keys = keys(sessionId);
        return redis.execute(LOAD_STATE, keys.all(), String.valueOf(SESSION_TTL.toMillis()))
                .next()
                .flatMap(json -> decodeSnapshot(json, principal));
    }

    public Mono<Long> acquireRefresh(String sessionId, long generation, String owner) {
        return redis.execute(
                        ACQUIRE,
                        keys(sessionId).all(),
                        owner,
                        String.valueOf(generation),
                        String.valueOf(Duration.ofSeconds(15).toMillis()),
                        String.valueOf(SESSION_TTL.toMillis()))
                .next();
    }

    public Mono<Boolean> releaseAfterSafeFailure(String sessionId, long generation, String owner) {
        return redis.execute(
                        RELEASE_SAFE_FAILURE,
                        keys(sessionId).all(),
                        owner,
                        String.valueOf(generation),
                        String.valueOf(Duration.ofSeconds(5).toMillis()))
                .next()
                .map(result -> result == 1);
    }

    public Mono<Boolean> invalidateGeneration(String sessionId, long generation, String owner) {
        return redis.execute(
                        INVALIDATE_GENERATION,
                        keys(sessionId).all(),
                        owner == null ? "" : owner,
                        String.valueOf(generation),
                        String.valueOf(SESSION_TTL.toMillis()))
                .next()
                .map(result -> result == 1);
    }

    public Mono<Void> releaseRefresh(String sessionId, String owner) {
        return redis.execute(RELEASE, List.of(keys(sessionId).lock()), owner).then();
    }

    public Mono<Void> invalidateSession(String sessionId) {
        return revoke(sessionId);
    }

    private Mono<Void> cacheLegacy(String sessionId, OAuth2AuthorizedClient client) {
        return encode(client)
                .flatMap(json -> redis.execute(
                                SAVE_INITIAL, keys(sessionId).all(), json, String.valueOf(SESSION_TTL.toMillis()))
                        .next())
                .then();
    }

    private Mono<Void> revoke(String sessionId) {
        return redis.execute(REVOKE, keys(sessionId).all(), String.valueOf(SESSION_TTL.toMillis()))
                .then();
    }

    private Mono<AuthorizedClientState> decodeSnapshot(String json, Authentication principal) {
        try {
            SnapshotDocument snapshot = objectMapper.readValue(json, SnapshotDocument.class);
            if ("revoked".equals(snapshot.status())) return Mono.error(new RevokedSessionException());
            if ("missing".equals(snapshot.status())) return Mono.empty();
            if (!"ready".equals(snapshot.status()) || snapshot.client() == null || snapshot.generation() == null)
                return Mono.error(new AmbiguousRefreshException());
            return decode(snapshot.client(), principal)
                    .map(client -> new AuthorizedClientState(client, Long.parseLong(snapshot.generation())));
        } catch (RuntimeException invalid) {
            return Mono.error(new AmbiguousRefreshException());
        }
    }

    private Mono<OAuth2AuthorizedClient> decode(String json, Authentication principal) {
        try {
            TokenDocument document = objectMapper.readValue(json, TokenDocument.class);
            if (!document.registrationId().equals("identity")
                    || !document.principalName().equals(principal.getName())
                    || document.accessToken().isBlank()
                    || document.accessExpiresAt() == null) return Mono.error(new AmbiguousRefreshException());
            return registrations.findByRegistrationId(document.registrationId()).map(registration -> {
                var accessToken = new OAuth2AccessToken(
                        OAuth2AccessToken.TokenType.BEARER,
                        document.accessToken(),
                        document.accessIssuedAt(),
                        document.accessExpiresAt(),
                        Set.copyOf(document.accessScopes()));
                OAuth2RefreshToken refreshToken = document.refreshToken() == null
                        ? null
                        : new OAuth2RefreshToken(document.refreshToken(), document.refreshIssuedAt());
                return new OAuth2AuthorizedClient(registration, document.principalName(), accessToken, refreshToken);
            });
        } catch (RuntimeException invalid) {
            return Mono.error(new AmbiguousRefreshException());
        }
    }

    private Mono<String> encode(OAuth2AuthorizedClient client) {
        var accessToken = client.getAccessToken();
        var refreshToken = client.getRefreshToken();
        TokenDocument document = new TokenDocument(
                client.getClientRegistration().getRegistrationId(),
                client.getPrincipalName(),
                accessToken.getTokenValue(),
                accessToken.getIssuedAt(),
                accessToken.getExpiresAt(),
                accessToken.getScopes(),
                refreshToken == null ? null : refreshToken.getTokenValue(),
                refreshToken == null ? null : refreshToken.getIssuedAt());
        try {
            return Mono.just(objectMapper.writeValueAsString(document));
        } catch (JacksonException invalid) {
            return Mono.error(new AmbiguousRefreshException());
        }
    }

    private Keys keys(String sessionId) {
        try {
            String digest = Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(
                            MessageDigest.getInstance("SHA-256").digest(sessionId.getBytes(StandardCharsets.UTF_8)));
            String base = PREFIX + digest + ":identity:";
            return new Keys(
                    base + "tokens",
                    base + "generation",
                    base + "lock",
                    base + "inflight",
                    base + "revoked",
                    base + "cooldown");
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private record Keys(
            String client, String generation, String lock, String inflight, String revoked, String cooldown) {
        private List<String> all() {
            return List.of(client, generation, lock, inflight, revoked, cooldown);
        }
    }

    public record AuthorizedClientState(OAuth2AuthorizedClient client, long generation) {}

    private record TokenDocument(
            String registrationId,
            String principalName,
            String accessToken,
            Instant accessIssuedAt,
            Instant accessExpiresAt,
            Set<String> accessScopes,
            String refreshToken,
            Instant refreshIssuedAt) {}

    private record SnapshotDocument(String status, String client, String generation) {}

    public static final class AmbiguousRefreshException extends RuntimeException {
        public AmbiguousRefreshException() {
            super("The session token generation could not be safely recovered.");
        }
    }

    public static final class RevokedSessionException extends RuntimeException {
        public RevokedSessionException() {
            super("The BFF session has been revoked.");
        }
    }
}
