package com.ecommerce.api.config;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import com.ecommerce.api.shared.error.ApiProblems;

@Configuration
@EnableMethodSecurity
public class ResourceServerSecurityConfiguration {
    @Bean
    JwtDecoder ecommerceJwtDecoder(
            @Value("${identity.jwk-set-uri}") String jwkSetUri,
            @Value("${identity.issuer}") String issuer,
            @Value("${identity.audience}") String audience) {
        return decoder(jwkSetUri, issuer, audience);
    }

    static JwtDecoder decoder(String jwkSetUri, String issuer, String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> jwt.getAudience() != null
                        && jwt.getAudience().contains(audience)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid audience", null));
        OAuth2TokenValidator<Jwt> subjectAndIssuedAt = jwt -> jwt.getSubject() != null
                        && !jwt.getSubject().isBlank()
                        && jwt.getIssuedAt() != null
                        && jwt.getExpiresAt() != null
                        && validSubject(jwt.getSubject())
                        && validPermissions(jwt.getClaims().get("permissions"))
                        && validStringList(jwt.getClaims().get("roles"))
                        && validScope(jwt.getClaims().get("scope"))
                        && validIssuedAt(jwt.getIssuedAt(), jwt.getExpiresAt())
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Missing identity claims", null));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtIssuerValidator(issuer),
                new JwtTimestampValidator(Duration.ofSeconds(30)),
                audienceValidator,
                subjectAndIssuedAt));
        return decoder;
    }

    private static boolean validSubject(String subject) {
        try {
            UUID.fromString(subject);
            return true;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static boolean validPermissions(Object permissions) {
        if (!(permissions instanceof List<?> values)) {
            return false;
        }
        return values.stream().allMatch(value -> value instanceof String);
    }

    private static boolean validStringList(Object values) {
        return values instanceof List<?> list && list.stream().allMatch(value -> value instanceof String);
    }

    private static boolean validScope(Object scope) {
        return scope instanceof String;
    }

    private static boolean validIssuedAt(Instant issuedAt, Instant expiresAt) {
        return !issuedAt.isAfter(Instant.now().plusSeconds(30)) && expiresAt.isAfter(issuedAt);
    }

    @Bean
    JwtAuthenticationConverter ecommerceJwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new Converter<>() {
            @Override
            public Collection<GrantedAuthority> convert(Jwt jwt) {
                List<GrantedAuthority> authorities = new ArrayList<>();
                Object permissions = jwt.getClaims().get("permissions");
                if (permissions instanceof List<?> values) {
                    values.stream()
                            .filter(String.class::isInstance)
                            .map(String.class::cast)
                            .forEach(value -> authorities.add(new SimpleGrantedAuthority("PERM_" + value)));
                }
                Object scopes = jwt.getClaims().get("scope");
                if (scopes instanceof String value) {
                    for (String scope : value.split(" ")) {
                        if (!scope.isBlank()) authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope));
                    }
                }
                return authorities;
            }
        });
        return converter;
    }

    @Bean
    SecurityFilterChain ecommerceSecurityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter ecommerceJwtAuthenticationConverter,
            ApiProblems problems,
            ObjectProvider<
                            Customizer<
                                    AuthorizeHttpRequestsConfigurer<HttpSecurity>
                                            .AuthorizationManagerRequestMatcherRegistry>>
                    authorizationRules)
            throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> {
                    authorizationRules.orderedStream().forEach(rule -> rule.customize(authorize));
                    authorize
                            .requestMatchers(HttpMethod.POST, "/api/public/shops/*/cart/quote")
                            .permitAll()
                            .requestMatchers(
                                    HttpMethod.GET,
                                    "/api/public/shops",
                                    "/api/public/products",
                                    "/api/public/shops/*/products/*")
                            .permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/workspaces")
                            .access((authentication, context) ->
                                    new AuthorizationDecision(authentication.get().getAuthorities().stream()
                                            .map(GrantedAuthority::getAuthority)
                                            .anyMatch("SCOPE_ecommerce.api"::equals)))
                            .anyRequest()
                            .denyAll();
                })
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, exception) ->
                                problems.writeSecurity(request, response, HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, exception) ->
                                problems.writeSecurity(request, response, HttpStatus.FORBIDDEN)))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .authenticationEntryPoint((request, response, exception) ->
                                problems.writeSecurity(request, response, HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, exception) ->
                                problems.writeSecurity(request, response, HttpStatus.FORBIDDEN))
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(ecommerceJwtAuthenticationConverter)));
        return http.build();
    }

    @Bean
    Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry>
            categoryAuthorizationRules() {
        return rules -> rules.requestMatchers(HttpMethod.GET, "/api/admin/categories", "/api/admin/categories/**")
                .access(ecommercePermission("category:read"))
                .requestMatchers(HttpMethod.POST, "/api/admin/categories", "/api/admin/categories/*/move")
                .access(ecommercePermission("category:write"))
                .requestMatchers(HttpMethod.PUT, "/api/admin/categories/*", "/api/admin/categories/sibling-order")
                .access(ecommercePermission("category:write"))
                .requestMatchers(HttpMethod.DELETE, "/api/admin/categories/*")
                .access(ecommercePermission("category:delete"));
    }

    @Bean
    Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry>
            brandAuthorizationRules() {
        return rules -> rules.requestMatchers(HttpMethod.GET, "/api/admin/brands", "/api/admin/brands/**")
                .access(ecommercePermission("brand:read"))
                .requestMatchers(HttpMethod.POST, "/api/admin/brands")
                .access(ecommercePermission("brand:write"))
                .requestMatchers(HttpMethod.PUT, "/api/admin/brands/*")
                .access(ecommercePermission("brand:write"))
                .requestMatchers(HttpMethod.DELETE, "/api/admin/brands/*")
                .access(ecommercePermission("brand:delete"));
    }

    @Bean
    Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry>
            variantOptionAuthorizationRules() {
        return rules -> rules.requestMatchers(
                        HttpMethod.GET, "/api/admin/variant-options", "/api/admin/variant-options/**")
                .access(ecommercePermission("variant-option:read"))
                .requestMatchers(HttpMethod.POST, "/api/admin/variant-options", "/api/admin/variant-options/*/values")
                .access(ecommercePermission("variant-option:write"))
                .requestMatchers(
                        HttpMethod.PUT, "/api/admin/variant-options/*", "/api/admin/variant-options/*/values/**")
                .access(ecommercePermission("variant-option:write"));
    }

    @Bean
    Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry>
            shopAuthorizationRules() {
        return rules -> rules.requestMatchers(HttpMethod.GET, "/api/admin/shops", "/api/admin/shops/**")
                .access(ecommercePermission("shop-admin:read"))
                .requestMatchers(HttpMethod.POST, "/api/admin/shops")
                .access(shopDelegationPermission())
                .requestMatchers(HttpMethod.PUT, "/api/admin/shops/*")
                .access(ecommercePermission("shop-admin:write"))
                .requestMatchers(HttpMethod.POST, "/api/admin/shops/*/activate")
                .access(shopDelegationPermission())
                .requestMatchers(
                        HttpMethod.GET,
                        "/api/shops/*/inventory",
                        "/api/shops/*/inventory/*",
                        "/api/shops/*/inventory/*/adjustments",
                        "/api/shops/*/inventory/*/activity",
                        "/api/shops/*/inventory/adjustments/*")
                .access(ecommercePermission("inventory:read"))
                .requestMatchers(
                        HttpMethod.GET,
                        "/api/shops/*/orders",
                        "/api/shops/*/orders/*",
                        "/api/shops/*/orders/*/commands/*")
                .access(ecommercePermission("order:read"))
                .requestMatchers(
                        HttpMethod.POST,
                        "/api/shops/*/after-sales",
                        "/api/shops/*/after-sales/*/cancel",
                        "/api/shops/*/after-sales/*/receive",
                        "/api/shops/*/after-sales/*/refund")
                .access(ecommercePermission("after-sales:write"))
                .requestMatchers(
                        HttpMethod.GET,
                        "/api/shops/*/after-sales",
                        "/api/shops/*/after-sales/*",
                        "/api/shops/*/orders/*/after-sales-context",
                        "/api/shops/*/after-sales/*/commands/*")
                .access(ecommercePermission("after-sales:read"))
                .requestMatchers(HttpMethod.POST, "/api/shops/*/orders")
                .access(ecommercePermission("order:create"))
                .requestMatchers(
                        HttpMethod.POST,
                        "/api/shops/*/orders/*/confirm",
                        "/api/shops/*/orders/*/ship",
                        "/api/shops/*/orders/*/deliver",
                        "/api/shops/*/orders/*/cancel")
                .access(ecommercePermission("order:write"))
                .requestMatchers(HttpMethod.POST, "/api/shops/*/inventory/*/adjustments")
                .access(ecommercePermission("inventory:write"))
                .requestMatchers(
                        HttpMethod.GET, "/api/shops/*/products/*/gallery", "/api/shops/*/products/*/publication")
                .access(ecommercePermission("product:read"))
                .requestMatchers(
                        HttpMethod.PUT,
                        "/api/shops/*/products/*/gallery",
                        "/api/shops/*/products/*/publication",
                        "/api/shops/*/products/*/skus/*/image")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.GET, "/api/shops/*/products/*/options")
                .access(ecommercePermission("product:read"))
                .requestMatchers(HttpMethod.PUT, "/api/shops/*/products/*/options")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.GET, "/api/shops/*/products/*/skus", "/api/shops/*/products/*/skus/*")
                .access(ecommercePermission("product:read"))
                .requestMatchers(HttpMethod.POST, "/api/shops/*/products/*/skus/batch")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.POST, "/api/shops/*/products/*/skus/combinations/lookup")
                .access(ecommercePermission("product:read"))
                .requestMatchers(HttpMethod.PUT, "/api/shops/*/products/*/skus/*/price")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.PUT, "/api/shops/*/products/*/skus/*")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.GET, "/api/shops/*/skus/by-code")
                .access(ecommercePermission("product:read"))
                .requestMatchers(HttpMethod.GET, "/api/shops/*/products/slug-suggestion")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.GET, "/api/shops/*/products", "/api/shops/*/products/*")
                .access(ecommercePermission("product:read"))
                .requestMatchers(HttpMethod.POST, "/api/shops/*/products")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.PUT, "/api/shops/*/products/*")
                .access(ecommercePermission("product:write"))
                .requestMatchers(HttpMethod.GET, "/api/shops/*/catalog/categories", "/api/shops/*/catalog/brands")
                .access(ecommercePermission("catalog-lookup:read"))
                .requestMatchers(
                        HttpMethod.GET,
                        "/api/shops/*/catalog/variant-options",
                        "/api/shops/*/catalog/variant-options/*/values")
                .access(ecommercePermission("catalog-lookup:read"))
                .requestMatchers(HttpMethod.GET, "/api/shops", "/api/shops/*", "/api/shops/*/access")
                .access(ecommercePermission("shop:read"))
                .requestMatchers(HttpMethod.PUT, "/api/shops/*")
                .access(ecommercePermission("shop:write"));
    }

    private AuthorizationManager<RequestAuthorizationContext> ecommercePermission(String permission) {
        return scopedPermission("ecommerce.api", permission);
    }

    static AuthorizationManager<RequestAuthorizationContext> scopedPermission(String scope, String permission) {
        return (authentication, context) -> {
            var authorities = authentication.get().getAuthorities();
            boolean hasScope =
                    authorities.stream().map(GrantedAuthority::getAuthority).anyMatch(("SCOPE_" + scope)::equals);
            boolean hasPermission =
                    authorities.stream().map(GrantedAuthority::getAuthority).anyMatch(("PERM_" + permission)::equals);
            return new AuthorizationDecision(hasScope && hasPermission);
        };
    }

    private AuthorizationManager<RequestAuthorizationContext> shopDelegationPermission() {
        return (authentication, context) -> {
            var current = authentication.get();
            var authorities = current.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .toList();
            boolean allowed = authorities.contains("SCOPE_ecommerce.api")
                    && authorities.contains("SCOPE_identity.admin")
                    && authorities.contains("PERM_administrator:read")
                    && authorities.contains("PERM_shop-admin:write")
                    && current
                            instanceof
                            org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
                                    jwt
                    && jwt.getToken().getAudience().contains("identity-api");
            return new AuthorizationDecision(allowed);
        };
    }
}
