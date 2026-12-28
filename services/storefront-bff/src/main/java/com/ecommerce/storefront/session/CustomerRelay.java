package com.ecommerce.storefront.session;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.WebSession;

import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

@Component
public class CustomerRelay {
    public static final String SUBJECT = "X-Storefront-Subject";
    private final CustomerTokens tokens;
    private final WebClient ecommerce;

    CustomerRelay(CustomerTokens tokens, @Value("${storefront.ecommerce-uri}") String origin) {
        this.tokens = tokens;
        ecommerce = WebClient.builder()
                .baseUrl(origin)
                .clientConnector(
                        new ReactorClientHttpConnector(HttpClient.create().disableRetry(true)))
                .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
                .build();
    }

    public Mono<ResponseEntity<byte[]>> quote(UUID shopId, byte[] body) {
        return relay(ecommerce
                .post()
                .uri("/api/public/shops/{shopId}/cart/quote", shopId)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body));
    }

    public Mono<ResponseEntity<byte[]>> account(
            OidcUser user, WebSession session, String expected, HttpMethod method, String path, byte[] body) {
        if ((body != null || expected != null) && !user.getSubject().equals(expected)) {
            return Mono.just(ResponseEntity.status(409)
                    .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body("{\"code\":\"CART_SESSION_CHANGED\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        }
        return tokens.access(session, user.getSubject()).flatMap(access -> {
            var request = ecommerce.method(method).uri(path).headers(headers -> headers.setBearerAuth(access));
            if (body == null) return relay(expected == null ? request : request.header(SUBJECT, user.getSubject()));
            return relay(request.header(SUBJECT, user.getSubject())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body));
        });
    }

    private Mono<ResponseEntity<byte[]>> relay(WebClient.RequestHeadersSpec<?> request) {
        return request.accept(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON)
                .exchangeToMono(response -> {
                    int status = response.statusCode().value();
                    if (status != 200 && status != 201 && !response.statusCode().is4xxClientError())
                        return failure(502);
                    var type = response.headers().contentType().orElse(MediaType.APPLICATION_OCTET_STREAM);
                    if (!MediaType.APPLICATION_JSON.isCompatibleWith(type)
                            && !MediaType.APPLICATION_PROBLEM_JSON.isCompatibleWith(type))
                        return failure(status < 300 ? 502 : status);
                    return response.bodyToMono(byte[].class)
                            .map(bytes -> ResponseEntity.status(status)
                                    .cacheControl(CacheControl.noStore())
                                    .contentType(type)
                                    .body(bytes))
                            .switchIfEmpty(failure(status < 300 ? 502 : status));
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
