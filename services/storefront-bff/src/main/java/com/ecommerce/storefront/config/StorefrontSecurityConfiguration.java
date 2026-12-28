package com.ecommerce.storefront.config;

import java.net.URI;
import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.security.config.web.server.*;
import org.springframework.security.oauth2.client.*;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.server.*;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.web.server.*;
import org.springframework.security.web.server.context.WebSessionServerSecurityContextRepository;
import org.springframework.security.web.server.csrf.*;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.*;
import org.springframework.web.server.*;
import org.springframework.web.server.session.*;
import org.springframework.web.util.UriComponentsBuilder;

import com.ecommerce.storefront.session.CustomerTokens;

import reactor.core.publisher.Mono;

@Configuration
class StorefrontSecurityConfiguration {
    private static final String LOGIN = "/oauth2/authorization/storefront";
    private static final String CALLBACK = "/login/oauth2/code/storefront";
    private static final String CUSTOMER = "/api/storefront/customer/**";
    private static final String LOGOUT = "/api/storefront/logout";
    private final String origin;

    StorefrontSecurityConfiguration(@Value("${storefront.public-origin}") String origin) {
        var uri = URI.create(origin);
        if (!origin.equals("http://localhost:3100")
                && (!"https".equals(uri.getScheme())
                        || uri.getHost() == null
                        || uri.getUserInfo() != null
                        || !origin.equals("https://" + uri.getRawAuthority())))
            throw new IllegalArgumentException("Invalid Storefront origin");
        this.origin = origin;
    }

    @Bean
    WebSessionIdResolver sessionIds() {
        var resolver = new CookieWebSessionIdResolver();
        resolver.setCookieName("STOREFRONT_SESSION");
        resolver.addCookieInitializer(cookie -> cookie.httpOnly(true)
                .secure(origin.startsWith("https:"))
                .sameSite("Lax")
                .path("/"));
        return resolver;
    }

    @Bean
    ReactiveClientRegistrationRepository registrations(
            @Value("${storefront.issuer}") String issuer, @Value("${storefront.client-secret}") String secret) {
        return new InMemoryReactiveClientRegistrationRepository(ClientRegistration.withRegistrationId("storefront")
                .clientId("storefront-bff")
                .clientSecret(secret)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .scope("openid", "profile", "storefront.api")
                .redirectUri(origin + CALLBACK)
                .issuerUri(issuer)
                .authorizationUri(issuer + "/oauth2/authorize")
                .tokenUri(issuer + "/oauth2/token")
                .jwkSetUri(issuer + "/oauth2/jwks")
                .build());
    }

    @Bean
    SecurityWebFilterChain security(
            ServerHttpSecurity http,
            ReactiveClientRegistrationRepository registrations,
            CustomerTokens tokens,
            @Value("${storefront.client-secret}") String secret) {
        var clients = new WebSessionServerOAuth2AuthorizedClientRepository();
        var csrfTokens = new WebSessionServerCsrfTokenRepository();
        var contexts = new WebSessionServerSecurityContextRepository();
        var writes = ServerWebExchangeMatchers.pathMatchers(HttpMethod.POST, LOGOUT, CUSTOMER);
        var csrfRequired = new OrServerWebExchangeMatcher(
                writes, ServerWebExchangeMatchers.pathMatchers(HttpMethod.PUT, CUSTOMER));
        WebFilter boundary = (exchange, chain) -> {
            var request = exchange.getRequest();
            var path = request.getPath().value();
            var origins = request.getHeaders().get(HttpHeaders.ORIGIN);
            boolean cart =
                    path.startsWith("/api/storefront/customer/") || path.endsWith("/cart/quote") || path.equals(LOGOUT);
            if ((origins != null || (cart && request.getMethod() != HttpMethod.GET))
                    && !List.of(origin).equals(origins))
                return problem(exchange, HttpStatus.FORBIDDEN, "ORIGIN_INVALID");
            if ((cart || path.equals("/api/storefront/session"))
                    && request.getHeaders().containsHeader(HttpHeaders.AUTHORIZATION))
                return problem(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN");
            if (path.equals(LOGIN) || path.equals(CALLBACK)) {
                if (secret.isBlank() || request.getMethod() != HttpMethod.GET)
                    return problem(exchange, HttpStatus.SERVICE_UNAVAILABLE, "LOGIN_UNAVAILABLE");
                return chain.filter(exchange).timeout(Duration.ofSeconds(10));
            }
            return chain.filter(exchange);
        };
        return http.securityContextRepository(contexts)
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                .addFilterBefore(boundary, SecurityWebFiltersOrder.CSRF)
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens)
                        .requireCsrfProtectionMatcher(csrfRequired)
                        .accessDeniedHandler((exchange, error) -> {
                            // A switched cookie also invalidates the first tab's CSRF token.
                            var request = exchange.getRequest();
                            if (!request.getPath().value().startsWith("/api/storefront/customer/"))
                                return problem(exchange, HttpStatus.FORBIDDEN, "CSRF_INVALID");
                            String expected = request.getHeaders().getFirst("X-Storefront-Subject");
                            return contexts.load(exchange)
                                    .map(context -> context.getAuthentication().getName())
                                    .defaultIfEmpty("")
                                    .flatMap(actual -> {
                                        if (actual.isEmpty())
                                            return problem(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED");
                                        if (expected != null && !actual.equals(expected))
                                            return problem(exchange, HttpStatus.CONFLICT, "CART_SESSION_CHANGED");
                                        return problem(exchange, HttpStatus.FORBIDDEN, "CSRF_INVALID");
                                    });
                        }))
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .authorizeExchange(auth -> auth.pathMatchers(CUSTOMER)
                        .authenticated()
                        .anyExchange()
                        .permitAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        (exchange, error) -> problem(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED")))
                .oauth2Login(login -> login.authorizationRequestResolver(new CartLogin(registrations))
                        .authorizedClientRepository(clients)
                        .authenticationSuccessHandler((filter, auth) -> {
                            var exchange = filter.getExchange();
                            return clients.<OAuth2AuthorizedClient>loadAuthorizedClient("storefront", auth, exchange)
                                    .switchIfEmpty(Mono.error(new IllegalStateException("Missing Storefront client")))
                                    .flatMap(client ->
                                            exchange.getSession().flatMap(session -> tokens.save(session, client)))
                                    .then(clients.removeAuthorizedClient("storefront", auth, exchange))
                                    // First CSRF save changes the session ID. Rotate once before concurrent cart reads.
                                    .then(csrfTokens
                                            .generateToken(exchange)
                                            .flatMap(token -> csrfTokens.saveToken(exchange, token)))
                                    .then(redirect(exchange, ""));
                        })
                        .authenticationFailureHandler(
                                (filter, error) -> redirect(filter.getExchange(), "?error=authentication")))
                .build();
    }

    private Mono<Void> redirect(ServerWebExchange exchange, String suffix) {
        return exchange.getSession().flatMap(session -> {
            Object target = session.getAttributes().remove("returnTo");
            var response = exchange.getResponse();
            response.setStatusCode(HttpStatus.FOUND);
            response.getHeaders()
                    .setLocation(URI.create(origin + (target instanceof String path ? path : "/vi/cart") + suffix));
            return response.setComplete();
        });
    }

    private static Mono<Void> problem(ServerWebExchange exchange, HttpStatus status, String code) {
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        return response.writeWith(Mono.just(response.bufferFactory()
                .wrap(("{\"code\":\"" + code + "\"}").getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    }

    private static final String UUID_PATH = "[a-fA-F0-9]{8}(-[a-fA-F0-9]{4}){3}-[a-fA-F0-9]{12}";

    private static final class CartLogin implements ServerOAuth2AuthorizationRequestResolver {
        final DefaultServerOAuth2AuthorizationRequestResolver delegate;

        CartLogin(ReactiveClientRegistrationRepository registrations) {
            delegate = new DefaultServerOAuth2AuthorizationRequestResolver(registrations);
            delegate.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        }

        @Override
        public Mono<OAuth2AuthorizationRequest> resolve(ServerWebExchange exchange) {
            return resolve(exchange, null);
        }

        @Override
        public Mono<OAuth2AuthorizationRequest> resolve(ServerWebExchange exchange, String registrationId) {
            if (!exchange.getRequest().getPath().value().equals(LOGIN)) return Mono.empty();
            String path = exchange.getRequest().getQueryParams().getFirst("returnTo");
            String target = path != null
                            && path.matches("/(vi|en)/(cart|orders|shops/" + UUID_PATH + "/(cart|checkout|orders/"
                                    + UUID_PATH + "))")
                    ? path
                    : "/vi/cart";
            return delegate.resolve(exchange)
                    .flatMap(request -> exchange.getSession().map(session -> {
                        session.getAttributes().put("returnTo", target);
                        String url = UriComponentsBuilder.fromUriString(request.getAuthorizationRequestUri())
                                .queryParam("ui_locales", target.substring(1, 3))
                                .build(true)
                                .toUriString();
                        return OAuth2AuthorizationRequest.from(request)
                                .authorizationRequestUri(url)
                                .build();
                    }));
        }
    }
}
