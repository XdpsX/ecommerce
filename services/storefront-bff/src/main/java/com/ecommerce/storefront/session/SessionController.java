package com.ecommerce.storefront.session;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.*;

import reactor.core.publisher.Mono;

@RestController
class SessionController {
    private final CustomerTokens tokens;

    SessionController(CustomerTokens tokens) {
        this.tokens = tokens;
    }

    record Session(boolean authenticated, String subject, String displayName, String csrfToken) {}

    @GetMapping("/api/storefront/session")
    Mono<Session> session(@AuthenticationPrincipal OidcUser user, ServerWebExchange exchange, WebSession session) {
        Mono<CsrfToken> csrf = exchange.getRequiredAttribute(CsrfToken.class.getName());
        if (user == null) return csrf.map(token -> new Session(false, null, null, token.getToken()));
        return tokens.access(session, user.getSubject())
                .then(csrf)
                .map(token -> new Session(true, user.getSubject(), user.getFullName(), token.getToken()));
    }
}
