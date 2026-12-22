package com.ecommerce.media.asset.adapter.http;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.ecommerce.media.asset.application.exception.ShopAccessException;
import com.ecommerce.media.config.MediaProperties;
import com.sun.net.httpserver.HttpServer;

class BoundedEcommerceAccessClientTest {
    @Test
    void sendsOnlyBearerToTheFixedShopAccessPathAndAcceptsEmptyNoContent() throws Exception {
        AtomicReference<String> path = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = server(exchange -> {
            path.set(exchange.getRequestURI().toString());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        try (BoundedEcommerceAccessClient client = client(server)) {
            UUID shopId = UUID.randomUUID();
            client.verify(shopId, "opaque-token");
            assertThat(path.get()).isEqualTo("/api/shops/" + shopId + "/access");
            assertThat(authorization.get()).isEqualTo("Bearer opaque-token");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void doesNotFollowRedirectsAndMapsOversizedBodiesToUnavailable() throws Exception {
        AtomicInteger redirectedRequests = new AtomicInteger();
        HttpServer server = server(exchange -> {
            if (exchange.getRequestURI().getPath().endsWith("/access")) {
                exchange.getResponseHeaders().add("Location", "/redirect-target");
                exchange.sendResponseHeaders(302, -1);
            } else {
                redirectedRequests.incrementAndGet();
                exchange.sendResponseHeaders(204, -1);
            }
            exchange.close();
        });
        try (BoundedEcommerceAccessClient client = client(server)) {
            assertUnavailable(() -> client.verify(UUID.randomUUID(), "token"));
            assertThat(redirectedRequests).hasValue(0);
        } finally {
            server.stop(0);
        }

        HttpServer oversized = server(exchange -> {
            byte[] body = new byte[65_537];
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        try (BoundedEcommerceAccessClient client = client(oversized)) {
            assertUnavailable(() -> client.verify(UUID.randomUUID(), "token"));
        } finally {
            oversized.stop(0);
        }
    }

    @Test
    void rejectsUntrustedOriginsAndMapsConnectionFailureToUnavailable() throws Exception {
        MediaProperties invalidProperties = new MediaProperties();
        invalidProperties.setEcommerceUri("https://user:secret@ecommerce.example.test/path");
        assertThatThrownBy(() -> new BoundedEcommerceAccessClient(invalidProperties))
                .isInstanceOf(IllegalStateException.class);

        HttpServer server = server(exchange -> {
            exchange.getResponseBody().close();
        });
        int port = server.getAddress().getPort();
        server.stop(0);
        MediaProperties properties = new MediaProperties();
        properties.setEcommerceUri("http://127.0.0.1:" + port);
        try (BoundedEcommerceAccessClient client = new BoundedEcommerceAccessClient(properties)) {
            assertUnavailable(() -> client.verify(UUID.randomUUID(), "token"));
        }
    }

    @Test
    void rejectsVerifierPoolOverflowAndRecoversAfterAdmittedRequestsFinish() throws Exception {
        CountDownLatch entered = new CountDownLatch(8);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService serverExecutor = Executors.newFixedThreadPool(8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(serverExecutor);
        server.createContext("/", exchange -> {
            entered.countDown();
            try {
                if (!release.await(2, TimeUnit.SECONDS)) {
                    exchange.sendResponseHeaders(503, -1);
                } else {
                    exchange.sendResponseHeaders(204, -1);
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                exchange.sendResponseHeaders(503, -1);
            } finally {
                exchange.close();
            }
        });
        server.start();
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try (BoundedEcommerceAccessClient client = client(server)) {
            List<Future<?>> admitted = new ArrayList<>();
            for (int index = 0; index < 8; index++) {
                admitted.add(executor.submit(() -> client.verify(UUID.randomUUID(), "token")));
            }
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertUnavailable(() -> client.verify(UUID.randomUUID(), "overflow-token"));
            release.countDown();
            for (Future<?> request : admitted) request.get(2, TimeUnit.SECONDS);
            client.verify(UUID.randomUUID(), "recovered-token");
        } finally {
            release.countDown();
            executor.shutdownNow();
            serverExecutor.shutdownNow();
            server.stop(0);
        }
    }

    private static HttpServer server(com.sun.net.httpserver.HttpHandler handler) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", handler);
        server.start();
        return server;
    }

    private static BoundedEcommerceAccessClient client(HttpServer server) {
        MediaProperties properties = new MediaProperties();
        properties.setEcommerceUri("http://127.0.0.1:" + server.getAddress().getPort());
        return new BoundedEcommerceAccessClient(properties);
    }

    private static void assertUnavailable(Runnable operation) {
        assertThatThrownBy(operation::run)
                .isInstanceOf(ShopAccessException.class)
                .extracting(error -> ((ShopAccessException) error).kind())
                .isEqualTo(ShopAccessException.Kind.UNAVAILABLE);
    }
}
