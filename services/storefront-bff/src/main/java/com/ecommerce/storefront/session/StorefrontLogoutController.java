package com.ecommerce.storefront.session;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.*;
import org.springframework.web.util.UriComponentsBuilder;

import reactor.core.publisher.Mono;

@RestController
class StorefrontLogoutController {
    private static final String CALLBACK = "/bff/storefront/logout/callback";
    private static final String PREFIX = "storefront:logout:";
    private final String origin;
    private final String issuer;
    private final CustomerTokens tokens;
    private final ReactiveStringRedisTemplate redis;

    StorefrontLogoutController(
            @Value("${storefront.public-origin}") String origin,
            @Value("${storefront.issuer}") String issuer,
            CustomerTokens tokens,
            ReactiveStringRedisTemplate redis) {
        this.origin = origin;
        this.issuer = issuer;
        this.tokens = tokens;
        this.redis = redis;
    }

    @PostMapping(value = "/api/storefront/logout", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    Mono<ResponseEntity<Void>> logout(
            @AuthenticationPrincipal OidcUser user, ServerWebExchange exchange, WebSession session) {
        if (user == null) return session.invalidate().thenReturn(unconfirmed());
        return tokens.takeLogoutHint(session, user.getSubject())
                .defaultIfEmpty(user.getIdToken().getTokenValue())
                .flatMap(hint -> session.invalidate()
                        .then(exchange.getFormData())
                        .flatMap(form -> logoutRedirect(hint, form.getFirst("lang"))));
    }

    private Mono<ResponseEntity<Void>> logoutRedirect(String hint, String lang) {
        String state = UUID.randomUUID().toString();
        String locale = "en".equals(lang) ? "en" : "vi";
        var location = UriComponentsBuilder.fromUriString(issuer + "/connect/logout")
                .queryParam("id_token_hint", hint)
                .queryParam("post_logout_redirect_uri", origin + CALLBACK)
                .queryParam("state", state)
                .build()
                .encode()
                .toUri();
        return redis.opsForValue()
                .setIfAbsent(PREFIX + state, locale, Duration.ofMinutes(5))
                .map(saved -> saved ? redirect(location) : unconfirmed())
                .onErrorReturn(unconfirmed());
    }

    @GetMapping(CALLBACK)
    Mono<ResponseEntity<Void>> callback(@RequestParam(required = false) String state) {
        if (state == null || !state.matches("[a-f0-9-]{36}")) return Mono.just(unconfirmed());
        return redis.opsForValue()
                .getAndDelete(PREFIX + state)
                .filter(locale -> locale.equals("vi") || locale.equals("en"))
                .map(locale -> redirect(URI.create(origin + "/" + locale + "/cart?logout=complete")))
                .defaultIfEmpty(unconfirmed())
                .onErrorReturn(unconfirmed());
    }

    private ResponseEntity<Void> unconfirmed() {
        return redirect(URI.create(origin + "/vi/cart?logout=unconfirmed"));
    }

    private static ResponseEntity<Void> redirect(URI location) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(location)
                .cacheControl(CacheControl.noStore())
                .build();
    }
}
