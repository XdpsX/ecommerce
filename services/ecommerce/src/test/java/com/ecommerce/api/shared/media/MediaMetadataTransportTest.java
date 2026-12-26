package com.ecommerce.api.shared.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.ecommerce.api.shared.error.MediaDependencyException;
import com.sun.net.httpserver.HttpServer;

class MediaMetadataTransportTest {
    @Test
    void shopRequestUsesFixedScopedPathAndRejectsHeaderInjectionBeforeSending() throws Exception {
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = server(exchange -> {
            path.set(exchange.getRequestURI().toString());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        try (MediaMetadataTransport transport = transport(server)) {
            UUID shop = UUID.randomUUID();
            UUID media = UUID.randomUUID();
            assertThatThrownBy(() -> transport.getShop(shop, media, "token\r\nX-Injected: yes", Duration.ofSeconds(1)))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(path.get()).isNull();
            assertThat(transport
                            .getShop(shop, media, "opaque-token", Duration.ofSeconds(1))
                            .status())
                    .isEqualTo(200);
            assertThat(path.get()).isEqualTo("/api/shops/" + shop + "/media/" + media);
            assertThat(authorization.get()).isEqualTo("Bearer opaque-token");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void remainingDeadlineCancelsDribblingBodyAndAllowsRecoveryWithoutReplay() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        CountDownLatch bodyStarted = new CountDownLatch(1);
        CountDownLatch releaseBody = new CountDownLatch(1);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var handlers = Executors.newVirtualThreadPerTaskExecutor()) {
            server.setExecutor(handlers);
            server.createContext("/", exchange -> {
                int number = requests.incrementAndGet();
                exchange.sendResponseHeaders(200, 2);
                try (var output = exchange.getResponseBody()) {
                    output.write('a');
                    output.flush();
                    if (number == 1) {
                        bodyStarted.countDown();
                        try {
                            releaseBody.await(5, TimeUnit.SECONDS);
                        } catch (InterruptedException exception) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    output.write('b');
                } finally {
                    exchange.close();
                }
            });
            server.start();
            try (MediaMetadataTransport transport = transport(server)) {
                long started = System.nanoTime();
                assertThatThrownBy(() -> transport.getShop(
                                UUID.randomUUID(), UUID.randomUUID(), "token", Duration.ofMillis(250)))
                        .isInstanceOf(MediaDependencyException.class);
                assertThat(bodyStarted.await(1, TimeUnit.SECONDS)).isTrue();
                assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(2));
                assertThat(requests).hasValue(1);
                releaseBody.countDown();
                assertThat(transport.get(UUID.randomUUID(), "token").status()).isEqualTo(200);
                assertThat(requests).hasValue(2);
                assertThatThrownBy(
                                () -> transport.getShop(UUID.randomUUID(), UUID.randomUUID(), "token", Duration.ZERO))
                        .isInstanceOf(MediaDependencyException.class);
                assertThat(requests).hasValue(2);
            } finally {
                releaseBody.countDown();
                server.stop(0);
            }
        }
    }

    @Test
    void platformAndShopRequestsShareFiniteAdmissionAndRecoverAfterExhaustion() throws Exception {
        CountDownLatch entered = new CountDownLatch(8);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        try (var handlers = Executors.newVirtualThreadPerTaskExecutor();
                var callers = Executors.newVirtualThreadPerTaskExecutor()) {
            server.setExecutor(handlers);
            server.createContext("/", exchange -> {
                requests.incrementAndGet();
                entered.countDown();
                try {
                    release.await(5, TimeUnit.SECONDS);
                    exchange.sendResponseHeaders(200, -1);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } finally {
                    exchange.close();
                }
            });
            server.start();
            try (MediaMetadataTransport transport = transport(server)) {
                List<Future<MediaMetadataTransport.Response>> occupied = new ArrayList<>();
                for (int index = 0; index < 8; index++) {
                    boolean platform = index % 2 == 0;
                    occupied.add(callers.submit(() -> platform
                            ? transport.get(UUID.randomUUID(), "platform-token")
                            : transport.getShop(
                                    UUID.randomUUID(), UUID.randomUUID(), "shop-token", Duration.ofSeconds(3))));
                }
                assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> transport.get(UUID.randomUUID(), "token"))
                        .isInstanceOf(MediaDependencyException.class);
                assertThatThrownBy(() ->
                                transport.getShop(UUID.randomUUID(), UUID.randomUUID(), "token", Duration.ofSeconds(1)))
                        .isInstanceOf(MediaDependencyException.class);
                assertThat(requests).hasValue(8);
                release.countDown();
                for (var response : occupied)
                    assertThat(response.get(2, TimeUnit.SECONDS).status()).isEqualTo(200);
                assertThat(transport
                                .getShop(UUID.randomUUID(), UUID.randomUUID(), "token", Duration.ofSeconds(1))
                                .status())
                        .isEqualTo(200);
                assertThat(requests).hasValue(9);
            } finally {
                release.countDown();
                server.stop(0);
            }
        }
    }

    @Test
    void sendsBearerToFixedMetadataPathAndReturnsResponseBody() throws Exception {
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = server(exchange -> {
            path.set(exchange.getRequestURI().toString());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = "{\"status\":\"READY\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try (MediaMetadataTransport transport = transport(server)) {
            UUID id = UUID.randomUUID();
            var response = transport.get(id, "opaque-token");
            assertThat(response.status()).isEqualTo(200);
            assertThat(new String(response.body(), StandardCharsets.UTF_8)).isEqualTo("{\"status\":\"READY\"}");
            assertThat(path.get()).isEqualTo("/api/admin/media/" + id);
            assertThat(authorization.get()).isEqualTo("Bearer opaque-token");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void doesNotFollowRedirectsAndRejectsOversizedMetadata() throws Exception {
        AtomicInteger redirected = new AtomicInteger();
        HttpServer server = server(exchange -> {
            if (exchange.getRequestURI().getPath().startsWith("/redirect")) {
                redirected.incrementAndGet();
                exchange.sendResponseHeaders(200, -1);
            } else {
                exchange.getResponseHeaders().add("Location", "/redirect-target");
                exchange.sendResponseHeaders(302, -1);
            }
            exchange.close();
        });
        try (MediaMetadataTransport transport = transport(server)) {
            assertThat(transport.get(UUID.randomUUID(), "token").status()).isEqualTo(302);
            assertThat(redirected).hasValue(0);
        } finally {
            server.stop(0);
        }

        HttpServer oversized = server(exchange -> {
            byte[] body = new byte[65_537];
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try (MediaMetadataTransport transport = transport(oversized)) {
            assertThatThrownBy(() -> transport.get(UUID.randomUUID(), "token"))
                    .isInstanceOf(MediaDependencyException.class);
        } finally {
            oversized.stop(0);
        }
    }

    @Test
    void rejectsUntrustedOriginsAndMapsConnectionFailureToUnavailable() throws Exception {
        assertThatThrownBy(() -> new MediaMetadataTransport("https://user:secret@media.example.test/path"))
                .isInstanceOf(IllegalStateException.class);

        HttpServer server = server(exchange -> exchange.close());
        int port = server.getAddress().getPort();
        server.stop(0);
        try (MediaMetadataTransport transport = new MediaMetadataTransport("http://127.0.0.1:" + port)) {
            assertThatThrownBy(() -> transport.get(UUID.randomUUID(), "token"))
                    .isInstanceOf(MediaDependencyException.class);
        }
    }

    private static MediaMetadataTransport transport(HttpServer server) {
        return new MediaMetadataTransport(
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", handler);
        server.start();
        return server;
    }
}
