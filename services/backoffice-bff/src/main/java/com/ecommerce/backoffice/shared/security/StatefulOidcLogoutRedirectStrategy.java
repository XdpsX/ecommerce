package com.ecommerce.backoffice.shared.security;

import java.net.URI;

import org.springframework.security.web.server.ServerRedirectStrategy;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.UriComponentsBuilder;

import reactor.core.publisher.Mono;

/** Adds the OIDC state parameter and records its one-time callback correlation. */
public final class StatefulOidcLogoutRedirectStrategy implements ServerRedirectStrategy {
    private final LogoutCorrelationStore correlation;
    private final URI missingOidcContextFallback;

    public StatefulOidcLogoutRedirectStrategy(LogoutCorrelationStore correlation, URI missingOidcContextFallback) {
        this.correlation = correlation;
        this.missingOidcContextFallback = missingOidcContextFallback;
    }

    @Override
    public Mono<Void> sendRedirect(ServerWebExchange exchange, URI location) {
        String query = location.getRawQuery();
        if (query == null || !query.contains("id_token_hint=") || !query.contains("post_logout_redirect_uri=")) {
            exchange.getResponse().setStatusCode(org.springframework.http.HttpStatus.SEE_OTHER);
            exchange.getResponse().getHeaders().setLocation(missingOidcContextFallback);
            exchange.getResponse().getHeaders().setCacheControl("no-store");
            return exchange.getResponse().setComplete();
        }
        return correlation.issue().flatMap(state -> {
            URI target = UriComponentsBuilder.fromUri(location)
                    .queryParam("state", state)
                    .build()
                    .encode()
                    .toUri();
            exchange.getResponse().setStatusCode(org.springframework.http.HttpStatus.SEE_OTHER);
            exchange.getResponse().getHeaders().setLocation(target);
            exchange.getResponse().getHeaders().setCacheControl("no-store");
            return exchange.getResponse().setComplete();
        });
    }
}
