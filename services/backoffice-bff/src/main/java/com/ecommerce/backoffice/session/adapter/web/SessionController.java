package com.ecommerce.backoffice.session.adapter.web;

import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

@RestController
public class SessionController {
    @GetMapping("/bff/session")
    public Mono<Map<String, String>> session(Authentication authentication) {
        Map<String, String> response = new java.util.LinkedHashMap<>();
        response.put("subject", authentication.getName());
        if (authentication.getPrincipal() instanceof OidcUser user) {
            addProfileClaim(response, "displayName", user, "name");
            addProfileClaim(response, "username", user, "preferred_username");
        }
        return Mono.just(response);
    }

    private void addProfileClaim(Map<String, String> response, String key, OidcUser user, String claim) {
        Object value = user.getUserInfo() == null ? null : user.getUserInfo().getClaim(claim);
        if (!(value instanceof String)) value = user.getIdToken().getClaim(claim);
        if (value instanceof String text && !text.isBlank() && text.codePointCount(0, text.length()) <= 100) {
            response.put(key, text);
        }
    }

    @GetMapping("/bff/csrf")
    public Mono<Map<String, String>> csrf(ServerWebExchange exchange) {
        Mono<CsrfToken> token = exchange.getAttribute(CsrfToken.class.getName());
        return token.map(value -> Map.of("token", value.getToken(), "headerName", value.getHeaderName()));
    }
}
