package com.ecommerce.api.product.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.MediaDependencyException;
import com.ecommerce.api.shared.media.MediaMetadataTransport;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

class ProductMediaClientTest {
    @Test
    void validatesScopedReadyImageAndMasksForeignOrUnavailableAssignments() throws Exception {
        UUID shop = UUID.randomUUID();
        UUID media = UUID.randomUUID();
        AtomicInteger status = new AtomicInteger(200);
        AtomicReference<String> body = new AtomicReference<>(metadata(shop, media));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try (MediaMetadataTransport transport = new MediaMetadataTransport(
                "http://127.0.0.1:" + server.getAddress().getPort())) {
            ProductMediaClient client =
                    new ProductMediaClient(transport, JsonMapper.builder().build());
            assertThat(client.requireShopReadyImage(shop, media, "token", Duration.ofSeconds(1))
                            .id())
                    .isEqualTo(media);
            for (String invalid : new String[] {
                metadata(UUID.randomUUID(), media),
                metadata(shop, UUID.randomUUID()),
                metadata(shop, media).replace("SHOP", "PLATFORM"),
                metadata(shop, media).replace("READY", "PENDING"),
                metadata(shop, media).replace("res.cloudinary.com", "attacker.example"),
                metadata(shop, media).replace("image.png\"", "image.png?signature=secret\"")
            }) {
                body.set(invalid);
                assertThatThrownBy(() -> client.requireShopReadyImage(shop, media, "token", Duration.ofSeconds(1)))
                        .isInstanceOf(BusinessException.class)
                        .hasMessage("The selected image cannot be assigned.");
            }
            for (int authStatus : new int[] {401, 403}) {
                status.set(authStatus);
                assertThatThrownBy(() -> client.requireShopReadyImage(shop, media, "token", Duration.ofSeconds(1)))
                        .isInstanceOf(authStatus == 401 ? BadCredentialsException.class : AccessDeniedException.class);
            }
            status.set(404);
            assertThatThrownBy(() -> client.requireShopReadyImage(shop, media, "token", Duration.ofSeconds(1)))
                    .isInstanceOf(BusinessException.class);
            for (int unavailable : new int[] {302, 429, 500, 503}) {
                status.set(unavailable);
                assertThatThrownBy(() -> client.requireShopReadyImage(shop, media, "token", Duration.ofSeconds(1)))
                        .isInstanceOf(MediaDependencyException.class);
            }
            status.set(200);
            body.set("{invalid-json");
            assertThatThrownBy(() -> client.requireShopReadyImage(shop, media, "token", Duration.ofSeconds(1)))
                    .isInstanceOf(MediaDependencyException.class);
        } finally {
            server.stop(0);
        }
    }

    private static String metadata(UUID shop, UUID media) {
        return """
                {"id":"%s","shopId":"%s","scope":"SHOP","status":"READY","image":{
                "id":"%s","url":"https://res.cloudinary.com/test/image/upload/image.png",
                "thumbnailUrl":"https://res.cloudinary.com/test/image/upload/c_limit,h_96,w_96/image.png",
                "previewUrl":"https://res.cloudinary.com/test/image/upload/c_limit,h_480,w_480/image.png"}}
                """.formatted(media, shop, media);
    }
}
