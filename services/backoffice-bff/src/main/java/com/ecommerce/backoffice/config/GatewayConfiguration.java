package com.ecommerce.backoffice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.*;
import org.springframework.cloud.gateway.route.builder.*;
import org.springframework.context.annotation.*;

@Configuration
public class GatewayConfiguration {
    @Bean
    RouteLocator routes(
            RouteLocatorBuilder builder,
            @Value("${bff.ecommerce-uri}") String ecommerce,
            @Value("${bff.media-uri}") String media) {
        return builder.routes()
                .route(
                        "ecommerce",
                        route -> route.path("/api/ecommerce/**")
                                .and()
                                .method("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE")
                                .filters(filters -> filters.removeRequestHeader("Cookie")
                                        .removeRequestHeader("X-CSRF-TOKEN")
                                        .removeRequestHeader("X-User")
                                        .removeRequestHeader("X-User-Id")
                                        .tokenRelay()
                                        .rewritePath("/api/ecommerce/(?<remaining>.*)", "/api/${remaining}")
                                        .removeResponseHeader("Set-Cookie"))
                                .uri(ecommerce))
                .route(
                        "media-create-upload-intents",
                        route -> route.path("/api/media/admin/media/upload-intents")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/admin/media/(?<remaining>.*)",
                                        "/api/admin/media/${remaining}"))
                                .uri(media))
                .route(
                        "media-complete-upload-intents",
                        route -> route.path("/api/media/admin/media/upload-intents/complete")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/admin/media/(?<remaining>.*)",
                                        "/api/admin/media/${remaining}"))
                                .uri(media))
                .route(
                        "media-upload-intent-status",
                        route -> route.path("/api/media/admin/media/upload-intents/status")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/admin/media/(?<remaining>.*)",
                                        "/api/admin/media/${remaining}"))
                                .uri(media))
                .route(
                        "media-image-download-link",
                        route -> route.path("/api/media/admin/media/*/download-link")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/admin/media/(?<id>[^/]+)/download-link",
                                        "/api/admin/media/${id}/download-link"))
                                .uri(media))
                .build();
    }

    private static GatewayFilterSpec mediaFilters(GatewayFilterSpec filters, String pattern, String replacement) {
        return filters.removeRequestHeader("Cookie")
                .removeRequestHeader("X-CSRF-TOKEN")
                .removeRequestHeader("X-User")
                .removeRequestHeader("X-User-Id")
                .tokenRelay()
                .rewritePath(pattern, replacement)
                .removeResponseHeader("Set-Cookie");
    }
}
