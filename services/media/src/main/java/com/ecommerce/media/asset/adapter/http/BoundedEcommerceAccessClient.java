package com.ecommerce.media.asset.adapter.http;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.annotation.PreDestroy;

import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.io.SocketConfig;
import org.apache.hc.core5.util.Timeout;
import org.springframework.stereotype.Component;

import com.ecommerce.media.asset.application.exception.ShopAccessException;
import com.ecommerce.media.config.MediaProperties;

/** A finite, isolated transport for point-in-time Ecommerce Shop ownership checks. */
@Component
public class BoundedEcommerceAccessClient implements AutoCloseable {
    private static final int MAX_CONNECTIONS = 8;
    private static final int MAX_RESPONSE_BYTES = 65_536;
    private static final Duration OPERATION_DEADLINE = Duration.ofSeconds(3);
    private final URI origin;
    private final PoolingHttpClientConnectionManager connections;
    private final CloseableHttpClient client;
    private final Semaphore admitted = new Semaphore(MAX_CONNECTIONS);
    private final ThreadPoolExecutor operations = new ThreadPoolExecutor(
            MAX_CONNECTIONS,
            MAX_CONNECTIONS,
            0,
            TimeUnit.MILLISECONDS,
            new SynchronousQueue<>(),
            threadFactory(),
            new ThreadPoolExecutor.AbortPolicy());

    public BoundedEcommerceAccessClient(MediaProperties properties) {
        origin = trustedOrigin(properties.getEcommerceUri());
        connections = PoolingHttpClientConnectionManagerBuilder.create()
                .setMaxConnTotal(MAX_CONNECTIONS)
                .setMaxConnPerRoute(MAX_CONNECTIONS)
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.ofSeconds(1))
                        .build())
                .setDefaultSocketConfig(
                        SocketConfig.custom().setSoTimeout(Timeout.ofSeconds(3)).build())
                .build();
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(100))
                .setResponseTimeout(Timeout.ofSeconds(3))
                .build();
        client = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .build();
    }

    public void verify(java.util.UUID shopId, String bearerToken) {
        if (shopId == null
                || bearerToken == null
                || bearerToken.isBlank()
                || bearerToken.indexOf('\r') >= 0
                || bearerToken.indexOf('\n') >= 0) {
            throw new ShopAccessException(ShopAccessException.Kind.UNAUTHENTICATED);
        }
        if (!admitted.tryAcquire()) throw unavailable();
        URI uri = origin.resolve("/api/shops/" + shopId + "/access");
        AtomicReference<HttpGet> activeRequest = new AtomicReference<>();
        FutureTask<Response> task = new FutureTask<>(() -> {
            HttpGet request = new HttpGet(uri);
            activeRequest.set(request);
            request.setHeader("Authorization", "Bearer " + bearerToken);
            try {
                return client.execute(
                        request,
                        response -> new Response(
                                response.getCode(),
                                readBody(
                                        response.getEntity() == null
                                                ? null
                                                : response.getEntity().getContent())));
            } finally {
                activeRequest.set(null);
            }
        });
        try {
            operations.execute(() -> {
                try {
                    task.run();
                } finally {
                    admitted.release();
                }
            });
        } catch (RuntimeException exception) {
            admitted.release();
            throw unavailable();
        }

        try {
            Response response = task.get(OPERATION_DEADLINE.toMillis(), TimeUnit.MILLISECONDS);
            switch (response.status()) {
                case 204 -> {
                    if (response.bodyBytes() != 0) throw unavailable();
                }
                case 401 -> throw new ShopAccessException(ShopAccessException.Kind.UNAUTHENTICATED);
                case 403 -> throw new ShopAccessException(ShopAccessException.Kind.FORBIDDEN);
                case 404 -> throw new ShopAccessException(ShopAccessException.Kind.NOT_FOUND);
                default -> throw unavailable();
            }
        } catch (TimeoutException exception) {
            cancel(task, activeRequest.get());
            throw unavailable();
        } catch (InterruptedException exception) {
            cancel(task, activeRequest.get());
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (ExecutionException exception) {
            throw unavailable();
        }
    }

    private static int readBody(InputStream input) throws IOException {
        if (input == null) return 0;
        try (input) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_RESPONSE_BYTES)
                    throw new IllegalStateException("Shop access response exceeded its limit.");
            }
            return total;
        }
    }

    private static URI trustedOrigin(String configured) {
        try {
            URI value = URI.create(configured);
            boolean localHttp = "http".equalsIgnoreCase(value.getScheme())
                    && ("localhost".equalsIgnoreCase(value.getHost())
                            || "127.0.0.1".equals(value.getHost())
                            || "::1".equals(value.getHost()));
            if (!value.isAbsolute()
                    || value.getHost() == null
                    || value.getUserInfo() != null
                    || value.getQuery() != null
                    || value.getFragment() != null
                    || value.getPath() != null && !value.getPath().isEmpty() && !"/".equals(value.getPath())
                    || !("https".equalsIgnoreCase(value.getScheme()) || localHttp)) {
                throw new IllegalArgumentException();
            }
            return new URI(value.getScheme(), null, value.getHost(), value.getPort(), null, null, null);
        } catch (RuntimeException | java.net.URISyntaxException exception) {
            throw new IllegalStateException("MEDIA_ECOMMERCE_URI must be a trusted HTTPS origin.");
        }
    }

    private static void cancel(FutureTask<?> task, HttpGet request) {
        if (request != null) request.cancel();
        task.cancel(true);
    }

    private static ShopAccessException unavailable() {
        return new ShopAccessException(ShopAccessException.Kind.UNAVAILABLE);
    }

    private static ThreadFactory threadFactory() {
        return task -> {
            Thread thread = new Thread(task, "media-ecommerce-access");
            thread.setDaemon(true);
            return thread;
        };
    }

    @PreDestroy
    @Override
    public void close() throws Exception {
        operations.shutdownNow();
        client.close();
        connections.close();
    }

    private record Response(int status, int bodyBytes) {}
}
