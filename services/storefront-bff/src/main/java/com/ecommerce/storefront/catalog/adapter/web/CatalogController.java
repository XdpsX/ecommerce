package com.ecommerce.storefront.catalog.adapter.web;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriBuilder;

import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/storefront")
class CatalogController {
    private final WebClient ecommerce;

    CatalogController(@Value("${storefront.ecommerce-uri}") String origin) {
        ecommerce = WebClient.builder()
                .baseUrl(origin)
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
                .build();
    }

    @GetMapping("/shops")
    Mono<ResponseEntity<byte[]>> shops(@RequestParam(defaultValue = "0") int page) {
        return get(uri -> uri.path("/api/public/shops").queryParam("page", page).build());
    }

    @GetMapping("/products")
    Mono<ResponseEntity<byte[]>> products(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "false") boolean inStock,
            @RequestParam(required = false) UUID shopId) {
        return get(uri -> {
            uri.path("/api/public/products")
                    .queryParam("page", page)
                    .queryParam("inStock", inStock)
                    .queryParam("q", "{q}");
            if (shopId != null) uri.queryParam("shopId", shopId);
            return uri.build(q);
        });
    }

    @GetMapping("/shops/{shopId}/products/{productId}")
    Mono<ResponseEntity<byte[]>> detail(@PathVariable UUID shopId, @PathVariable UUID productId) {
        return get(
                uri -> uri.path("/api/public/shops/{shop}/products/{product}").build(shopId, productId));
    }

    private Mono<ResponseEntity<byte[]>> get(Function<UriBuilder, URI> target) {
        return ecommerce
                .get()
                .uri(target)
                .accept(MediaType.APPLICATION_JSON)
                .exchangeToMono(response -> {
                    int status = response.statusCode().value();
                    if (status != 200) return failure(status == 400 || status == 404 ? status : 502);
                    var type = response.headers().contentType().orElse(MediaType.APPLICATION_OCTET_STREAM);
                    if (!MediaType.APPLICATION_JSON.isCompatibleWith(type)) return failure(502);
                    return response.bodyToMono(byte[].class)
                            .map(bytes -> ResponseEntity.ok()
                                    .cacheControl(CacheControl.noStore())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .body(bytes))
                            .switchIfEmpty(failure(502));
                })
                .timeout(Duration.ofSeconds(4))
                .onErrorResume(TimeoutException.class, error -> failure(504))
                .onErrorResume(error -> failure(502));
    }

    private static Mono<ResponseEntity<byte[]>> failure(int status) {
        return Mono.just(ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .build());
    }
}
