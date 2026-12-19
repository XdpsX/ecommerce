package com.ecommerce.backoffice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.route.*;
import org.springframework.cloud.gateway.route.builder.*;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;

@Configuration
public class GatewayConfiguration {
    @Bean
    RouteLocator routes(
            RouteLocatorBuilder builder,
            @Value("${bff.ecommerce-uri}") String ecommerce,
            @Value("${bff.media-uri}") String media,
            @Value("${bff.identity-uri}") String identity) {
        return builder.routes()
                .route(
                        "identity-administrator-list",
                        route -> route.path("/api/identity/admin/administrators")
                                .and()
                                .method("GET")
                                .filters(filters -> identityFilters(
                                        filters, "/api/identity/admin/administrators", "/api/admin/administrators"))
                                .uri(identity))
                .route(
                        "identity-administrator-detail",
                        route -> route.path("/api/identity/admin/administrators/*")
                                .and()
                                .method("GET")
                                .filters(filters -> identityFilters(
                                        filters,
                                        "/api/identity/admin/administrators/(?<remaining>.*)",
                                        "/api/admin/administrators/${remaining}"))
                                .uri(identity))
                .route(
                        "ecommerce",
                        route -> route.path("/api/ecommerce/**")
                                .and()
                                .method("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE")
                                .filters(filters -> filters.removeRequestHeader("Cookie")
                                        .removeRequestHeader("X-CSRF-TOKEN")
                                        .removeRequestHeader("X-User")
                                        .removeRequestHeader("X-User-Id")
                                        .removeRequestHeader("X-Actor")
                                        .removeRequestHeader("X-Actor-Id")
                                        .removeRequestHeader("X-Forwarded-User")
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
                        "media-platform-multipart-upload",
                        route -> route.path("/api/media/admin/media")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(filters, "/api/media/admin/media", "/api/admin/media"))
                                .uri(media))
                .route(
                        "media-platform-intent-lookup-disabled",
                        route -> route.path("/api/media/admin/media/upload-intents")
                                .and()
                                .method("GET", "DELETE")
                                .filters(filters -> filters.setStatus(HttpStatus.NOT_FOUND))
                                .uri(media))
                .route(
                        "media-platform-metadata",
                        route -> route.path("/api/media/admin/media/*")
                                .and()
                                .method("GET", "DELETE")
                                .filters(filters -> mediaFilters(
                                        filters, "/api/media/admin/media/(?<id>[^/]+)", "/api/admin/media/${id}"))
                                .uri(media))
                .route(
                        "media-shop-upload-intents",
                        route -> route.path("/api/media/shops/*/media/upload-intents")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/shops/(?<shopId>[^/]+)/media/(?<remaining>.*)",
                                        "/api/shops/${shopId}/media/${remaining}"))
                                .uri(media))
                .route(
                        "media-shop-upload-intents-complete",
                        route -> route.path("/api/media/shops/*/media/upload-intents/complete")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/shops/(?<shopId>[^/]+)/media/(?<remaining>.*)",
                                        "/api/shops/${shopId}/media/${remaining}"))
                                .uri(media))
                .route(
                        "media-shop-upload-intents-status",
                        route -> route.path("/api/media/shops/*/media/upload-intents/status")
                                .and()
                                .method("POST")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/shops/(?<shopId>[^/]+)/media/(?<remaining>.*)",
                                        "/api/shops/${shopId}/media/${remaining}"))
                                .uri(media))
                .route(
                        "media-shop-asset-management",
                        route -> route.path("/api/media/shops/*/media/*")
                                .and()
                                .method("GET", "DELETE")
                                .filters(filters -> mediaFilters(
                                        filters,
                                        "/api/media/shops/(?<shopId>[^/]+)/media/(?<id>[^/]+)",
                                        "/api/shops/${shopId}/media/${id}"))
                                .uri(media))
                .route(
                        "media-shop-multipart-upload-disabled",
                        route -> route.path("/api/media/shops/*/media")
                                .and()
                                .method("POST")
                                .filters(filters -> filters.setStatus(HttpStatus.NOT_FOUND))
                                .uri(media))
                .build();
    }

    private static GatewayFilterSpec identityFilters(GatewayFilterSpec filters, String pattern, String replacement) {
        return filters.removeRequestHeader("Cookie")
                .removeRequestHeader("X-CSRF-TOKEN")
                .removeRequestHeader("Authorization")
                .removeRequestHeader("X-User")
                .removeRequestHeader("X-User-Id")
                .tokenRelay()
                .rewritePath(pattern, replacement)
                .removeResponseHeader("Set-Cookie");
    }

    private static GatewayFilterSpec mediaFilters(GatewayFilterSpec filters, String pattern, String replacement) {
        return filters.removeRequestHeader("Cookie")
                .removeRequestHeader("X-CSRF-TOKEN")
                .removeRequestHeader("Authorization")
                .removeRequestHeader("X-User")
                .removeRequestHeader("X-User-Id")
                .removeRequestHeader("X-Actor")
                .removeRequestHeader("X-Actor-Id")
                .removeRequestHeader("X-Forwarded-User")
                .tokenRelay()
                .rewritePath(pattern, replacement)
                .removeResponseHeader("Set-Cookie");
    }
}
