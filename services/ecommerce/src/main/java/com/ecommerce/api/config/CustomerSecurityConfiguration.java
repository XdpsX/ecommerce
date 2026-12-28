package com.ecommerce.api.config;

import static com.ecommerce.api.config.ResourceServerSecurityConfiguration.scopedPermission;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import com.ecommerce.api.shared.error.ApiProblems;

@Configuration
class CustomerSecurityConfiguration {
    @Bean
    @Order(1)
    SecurityFilterChain customerSecurityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter converter,
            ApiProblems problems,
            @Value("${identity.jwk-set-uri}") String jwkSetUri,
            @Value("${identity.issuer}") String issuer)
            throws Exception {
        var decoder = ResourceServerSecurityConfiguration.decoder(jwkSetUri, issuer, "storefront-api");
        AuthenticationEntryPoint unauthorized =
                (request, response, ex) -> problems.writeSecurity(request, response, HttpStatus.UNAUTHORIZED);
        AccessDeniedHandler forbidden =
                (request, response, ex) -> problems.writeSecurity(request, response, HttpStatus.FORBIDDEN);
        String cart = "/api/customer/shops/*/cart";
        String orders = "/api/customer/shops/*/orders";
        var write = scopedPermission("storefront.api", "cart:write");
        return http.securityMatcher("/api/customer/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.requestMatchers(
                                HttpMethod.GET, "/api/customer/carts", cart, cart + "/imports/*")
                        .access(scopedPermission("storefront.api", "cart:read"))
                        .requestMatchers(HttpMethod.PUT, cart)
                        .access(write)
                        .requestMatchers(HttpMethod.POST, cart + "/imports")
                        .access(write)
                        .requestMatchers(HttpMethod.POST, orders)
                        .access(scopedPermission("storefront.api", "customer-order:create"))
                        .requestMatchers(HttpMethod.GET, "/api/customer/orders", orders + "/*", orders + "/*/placement")
                        .access(scopedPermission("storefront.api", "customer-order:read"))
                        .anyRequest()
                        .denyAll())
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .oauth2ResourceServer(server -> server.authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden)
                        .jwt(jwt -> jwt.decoder(decoder).jwtAuthenticationConverter(converter)))
                .build();
    }
}
