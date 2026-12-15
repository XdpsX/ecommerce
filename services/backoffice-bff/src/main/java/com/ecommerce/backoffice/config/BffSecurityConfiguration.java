package com.ecommerce.backoffice.config;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.*;
import org.springframework.security.config.web.server.*;
import org.springframework.security.oauth2.client.*;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.oidc.web.server.logout.OidcClientInitiatedServerLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.web.server.*;
import org.springframework.security.web.server.csrf.*;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;

import com.ecommerce.backoffice.shared.error.ApiProblems;
import com.ecommerce.backoffice.shared.security.LocaleAwareAuthorizationRequestResolver;
import com.ecommerce.backoffice.shared.security.LogoutCorrelationStore;
import com.ecommerce.backoffice.shared.security.RefreshAwareAuthorizedClientManager;
import com.ecommerce.backoffice.shared.security.SessionAuthorizedClientRepository;
import com.ecommerce.backoffice.shared.security.SessionExpiryFilter;
import com.ecommerce.backoffice.shared.security.StatefulOidcLogoutRedirectStrategy;

import reactor.core.publisher.Mono;

@Configuration
public class BffSecurityConfiguration {
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    ServerOAuth2AuthorizedClientRepository loginAuthorizedClients() {
        return new WebSessionServerOAuth2AuthorizedClientRepository();
    }

    @Bean
    SessionAuthorizedClientRepository authorizedClients(
            ReactiveClientRegistrationRepository registrations,
            org.springframework.data.redis.core.ReactiveStringRedisTemplate redis,
            tools.jackson.databind.ObjectMapper objectMapper) {
        return new SessionAuthorizedClientRepository(registrations, redis, objectMapper);
    }
    // Gateway TokenRelay supplies a principal but no exchange. Resolve the exchange
    // from Reactor context and read the Redis client saved on successful OAuth login.
    @Bean
    ReactiveOAuth2AuthorizedClientManager relayManager(
            ReactiveClientRegistrationRepository registrations,
            ServerOAuth2AuthorizedClientRepository loginAuthorizedClients,
            SessionAuthorizedClientRepository clients,
            Clock clock) {
        var manager = new org.springframework.security.oauth2.client.web.DefaultReactiveOAuth2AuthorizedClientManager(
                registrations, loginAuthorizedClients);
        manager.setAuthorizationSuccessHandler((client, principal, attributes) ->
                clients.saveAuthorizedClient(client, principal, (org.springframework.web.server.ServerWebExchange)
                        attributes.get(org.springframework.web.server.ServerWebExchange.class.getName())));
        manager.setAuthorizedClientProvider(
                org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientProviderBuilder.builder()
                        .refreshToken(refresh ->
                                // The coordinator calls this manager only inside its 30-second
                                // effective-expiry window. One extra second ensures Spring's
                                // strict boundary comparison also refreshes at exact equality.
                                refresh.clockSkew(Duration.ofSeconds(31)).clock(clock))
                        .build());
        manager.setAuthorizationFailureHandler((error, principal, attributes) -> Mono.error(error));
        return new RefreshAwareAuthorizedClientManager(manager, clients, clock);
    }

    @Bean
    org.springframework.web.filter.reactive.ServerWebExchangeContextFilter exchangeContext() {
        return new org.springframework.web.filter.reactive.ServerWebExchangeContextFilter();
    }

    @Bean
    org.springframework.web.server.session.WebSessionIdResolver sessionIds(
            @Value("${bff.secure-cookie}") boolean secure) {
        var resolver = new org.springframework.web.server.session.CookieWebSessionIdResolver();
        resolver.setCookieName("BACKOFFICE_SESSION");
        resolver.addCookieInitializer(
                cookie -> cookie.httpOnly(true).secure(secure).sameSite("Lax").path("/"));
        return resolver;
    }

    @Bean
    SecurityWebFilterChain security(
            ServerHttpSecurity http,
            ReactiveClientRegistrationRepository registrations,
            ServerOAuth2AuthorizedClientRepository clients,
            ApiProblems problems,
            LogoutCorrelationStore logoutCorrelation,
            SessionAuthorizedClientRepository authorizedClients,
            ReactiveOAuth2AuthorizedClientManager relayManager,
            Clock clock,
            @Value("${bff.public-origin}") String origin) {
        URI publicOrigin = URI.create(origin);
        if (publicOrigin.getHost() == null
                || publicOrigin.getRawQuery() != null
                || publicOrigin.getRawFragment() != null
                || !(origin.startsWith("https://") || origin.equals("http://localhost:3000"))) {
            throw new IllegalArgumentException(
                    "A trusted HTTPS public origin is required (localhost:3000 allowed locally).");
        }
        var resolver = new LocaleAwareAuthorizationRequestResolver(registrations);
        var expiry = new SessionExpiryFilter(relayManager, authorizedClients, problems, clock);
        var csrfRepository = new WebSessionServerCsrfTokenRepository();
        var csrfHandler = new ServerCsrfTokenRequestAttributeHandler();
        ServerCsrfTokenRequestHandler logoutFormCsrf = new ServerCsrfTokenRequestHandler() {
            @Override
            public void handle(org.springframework.web.server.ServerWebExchange exchange, Mono<CsrfToken> csrfToken) {
                csrfHandler.handle(exchange, csrfToken);
            }

            @Override
            public Mono<String> resolveCsrfTokenValue(
                    org.springframework.web.server.ServerWebExchange exchange, CsrfToken token) {
                if (exchange.getRequest().getPath().value().equals("/bff/logout")) {
                    return exchange.getFormData().flatMap(form -> Mono.justOrEmpty(form.getFirst("_csrf")));
                }
                return csrfHandler.resolveCsrfTokenValue(exchange, token);
            }
        };
        var oidcLogout = new OidcClientInitiatedServerLogoutSuccessHandler(registrations);
        oidcLogout.setPostLogoutRedirectUri(origin + "/bff/logout/callback");
        oidcLogout.setLogoutSuccessUrl(URI.create(origin + "/login?logout=unconfirmed"));
        oidcLogout.setRedirectStrategy(new StatefulOidcLogoutRedirectStrategy(
                logoutCorrelation, URI.create(origin + "/login?logout=unconfirmed")));

        return http.requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfRepository)
                        .csrfTokenRequestHandler(logoutFormCsrf)
                        .accessDeniedHandler(
                                (exchange, error) -> problems.write(exchange, HttpStatus.FORBIDDEN, "CSRF_INVALID")))
                .authorizeExchange(auth -> auth.pathMatchers(
                                "/bff/csrf",
                                "/bff/logout",
                                "/bff/logout/callback",
                                "/oauth2/authorization/identity",
                                "/login/oauth2/code/identity")
                        .permitAll()
                        .pathMatchers(
                                "/bff/session",
                                "/api/ecommerce/**",
                                "/api/media/admin/media/**",
                                "/api/identity/admin/administrators/**")
                        .authenticated()
                        .anyExchange()
                        .denyAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((exchange, error) ->
                                problems.write(exchange, HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED"))
                        .accessDeniedHandler(
                                (exchange, error) -> problems.write(exchange, HttpStatus.FORBIDDEN, "FORBIDDEN")))
                .oauth2Login(login -> login.authorizationRequestResolver(resolver)
                        .authorizedClientRepository(clients)
                        .authenticationSuccessHandler((filterExchange, authentication) -> {
                            var exchange = filterExchange.getExchange();
                            var oauth = (OAuth2AuthenticationToken) authentication;
                            return clients.<OAuth2AuthorizedClient>loadAuthorizedClient(
                                            oauth.getAuthorizedClientRegistrationId(), authentication, exchange)
                                    .switchIfEmpty(Mono.error(
                                            new IllegalStateException("Login authorized client is missing.")))
                                    .flatMap(client ->
                                            authorizedClients.saveAuthorizedClient(client, authentication, exchange))
                                    .then(exchange.getSession())
                                    .flatMap(session -> {
                                        Object saved = session.getAttributes().remove("returnTo");
                                        exchange.getResponse().setStatusCode(HttpStatus.FOUND);
                                        exchange.getResponse()
                                                .getHeaders()
                                                .setLocation(
                                                        URI.create(origin + (saved instanceof String s ? s : "/")));
                                        return exchange.getResponse().setComplete();
                                    });
                        })
                        .authenticationFailureHandler((filterExchange, error) -> {
                            var exchange = filterExchange.getExchange();
                            return exchange.getSession().flatMap(session -> {
                                Object saved = session.getAttributes().remove("returnTo");
                                var location = org.springframework.web.util.UriComponentsBuilder.fromUriString(origin)
                                        .path("/login")
                                        .queryParam("error", "authentication");
                                if (saved instanceof String returnTo && !returnTo.equals("/")) {
                                    location.queryParam("returnTo", returnTo);
                                }
                                var response = exchange.getResponse();
                                response.setStatusCode(HttpStatus.FOUND);
                                response.getHeaders()
                                        .setLocation(location.build().encode().toUri());
                                return response.setComplete();
                            });
                        }))
                .logout(logout -> logout.requiresLogout(
                                ServerWebExchangeMatchers.pathMatchers(HttpMethod.POST, "/bff/logout"))
                        .logoutSuccessHandler((webFilterExchange, authentication) -> webFilterExchange
                                .getExchange()
                                .getSession()
                                .flatMap(session -> authorizedClients
                                        .invalidateSession(session.getId())
                                        .then(oidcLogout.onLogoutSuccess(webFilterExchange, authentication)))))
                .addFilterBefore(expiry, SecurityWebFiltersOrder.AUTHORIZATION)
                .build();
    }
}
