package com.ecommerce.storefront.session;

import java.text.ParseException;
import java.util.List;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.*;

import com.nimbusds.jwt.JWTParser;

import reactor.core.publisher.Mono;

@RestController
class SessionController {
    private final CustomerTokens tokens;

    SessionController(CustomerTokens tokens) {
        this.tokens = tokens;
    }

    record Session(
            boolean authenticated, String subject, String displayName, String csrfToken, List<String> capabilities) {}

    private static List<String> capabilities(String access) {
        try {
            var claims = JWTParser.parse(access).getJWTClaimsSet();
            var permissions = claims.getStringListClaim("permissions");
            String scope = claims.getStringClaim("scope");
            if (permissions == null
                    || scope == null
                    || !List.of(scope.split(" ")).contains("storefront.api")) return List.of();
            return List.of("cart:read", "customer-order:create", "customer-order:read").stream()
                    .filter(permissions::contains)
                    .toList();
        } catch (ParseException e) {
            return List.of();
        }
    }

    @GetMapping("/api/storefront/session")
    Mono<Session> session(@AuthenticationPrincipal OidcUser user, ServerWebExchange exchange, WebSession session) {
        Mono<CsrfToken> csrf = exchange.getRequiredAttribute(CsrfToken.class.getName());
        if (user == null) return csrf.map(token -> new Session(false, null, null, token.getToken(), List.of()));
        return tokens.access(session, user.getSubject())
                .flatMap(access -> csrf.map(token -> new Session(
                        true, user.getSubject(), user.getFullName(), token.getToken(), capabilities(access))));
    }
}
