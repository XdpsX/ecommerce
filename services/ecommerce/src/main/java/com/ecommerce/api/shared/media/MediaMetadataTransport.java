package com.ecommerce.api.shared.media;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.SynchronousQueue;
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

import com.ecommerce.api.shared.error.MediaDependencyException;

public class MediaMetadataTransport implements AutoCloseable {
    private static final int MAX_CONNECTIONS = 8;
    private static final int MAX_BODY_BYTES = 65_536;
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
            runnable -> {
                Thread thread = new Thread(runnable, "ecommerce-media-metadata");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());

    public MediaMetadataTransport(String configuredOrigin) {
        origin = trustedOrigin(configuredOrigin);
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

    public Response get(UUID assetId, String bearerToken) {
        return get("/api/admin/media/" + assetId, assetId, bearerToken, Duration.ofSeconds(3));
    }

    public Response getShop(UUID shopId, UUID assetId, String bearerToken, Duration remainingDeadline) {
        if (shopId == null) throw new IllegalArgumentException("Media metadata request is invalid.");
        return get("/api/shops/" + shopId + "/media/" + assetId, assetId, bearerToken, remainingDeadline);
    }

    private Response get(String path, UUID assetId, String bearerToken, Duration remainingDeadline) {
        long started = System.nanoTime();
        if (assetId == null
                || bearerToken == null
                || bearerToken.isBlank()
                || bearerToken.indexOf('\r') >= 0
                || bearerToken.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Media metadata request is invalid.");
        }
        if (remainingDeadline == null || remainingDeadline.isZero() || remainingDeadline.isNegative()) {
            throw new MediaDependencyException();
        }
        long timeoutNanos = remainingDeadline.compareTo(Duration.ofSeconds(3)) < 0
                ? remainingDeadline.toNanos()
                : TimeUnit.SECONDS.toNanos(3);
        if (!admitted.tryAcquire()) throw new MediaDependencyException();
        HttpGet request = new HttpGet(origin.resolve(path));
        request.setHeader("Authorization", "Bearer " + bearerToken);
        AtomicReference<HttpGet> active = new AtomicReference<>(request);
        FutureTask<Response> task = new FutureTask<>(() -> {
            try {
                return client.execute(
                        request,
                        response -> new Response(
                                response.getCode(),
                                readBounded(
                                        response.getEntity() == null
                                                ? null
                                                : response.getEntity().getContent())));
            } finally {
                active.set(null);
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
            throw new MediaDependencyException();
        }
        try {
            return task.get(Math.max(0, timeoutNanos - (System.nanoTime() - started)), TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            cancel(task, active.get());
            Thread.currentThread().interrupt();
            throw new MediaDependencyException();
        } catch (ExecutionException | TimeoutException exception) {
            cancel(task, active.get());
            throw new MediaDependencyException();
        }
    }

    private static byte[] readBounded(InputStream input) throws IOException {
        if (input == null) return new byte[0];
        try (input;
                var output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) >= 0) {
                total += count;
                if (total > MAX_BODY_BYTES) throw new IOException("Media response exceeds its size limit.");
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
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
            throw new IllegalStateException("MEDIA_URI must be a trusted HTTPS origin.");
        }
    }

    private static void cancel(FutureTask<?> task, HttpGet request) {
        if (request != null) request.cancel();
        task.cancel(true);
    }

    @PreDestroy
    @Override
    public void close() throws Exception {
        operations.shutdownNow();
        client.close();
        connections.close();
    }

    public record Response(int status, byte[] body) {}
}
