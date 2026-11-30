package com.ecommerce.backoffice.shared.security;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Component;

import reactor.core.publisher.Mono;

@Component
public final class LogoutCorrelationStore {
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final String PREFIX = "backoffice:logout:correlation:";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ReactiveStringRedisTemplate redis;

    public LogoutCorrelationStore(ReactiveStringRedisTemplate redis) {
        this.redis = redis;
    }

    public Mono<String> issue() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return redis.opsForValue()
                .setIfAbsent(PREFIX + state, "pending", TTL)
                .flatMap(added -> Boolean.TRUE.equals(added) ? Mono.just(state) : issue());
    }

    public Mono<Boolean> consume(String state) {
        if (state == null || !state.matches("[A-Za-z0-9_-]{43}")) return Mono.just(false);
        return redis.opsForValue()
                .getAndDelete(PREFIX + state)
                .map("pending"::equals)
                .defaultIfEmpty(false);
    }
}
