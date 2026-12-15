package com.ecommerce.api.shop.adapter.http;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shop.application.exception.OwnerDelegationRejectedException;
import com.ecommerce.api.shop.application.exception.OwnerDelegationRejectedException.Reason;
import com.ecommerce.api.shop.application.exception.ShopError;
import com.ecommerce.api.shop.application.port.OwnerEligibilityVerifier;

import tools.jackson.databind.json.JsonMapper;

@Component
public final class IdentityOwnerEligibilityVerifier implements OwnerEligibilityVerifier {
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(5);

    private final URI baseUri;
    private final JsonMapper mapper;
    private final HttpClient client;
    private final ThreadPoolExecutor requests = new ThreadPoolExecutor(
            0,
            16,
            30,
            TimeUnit.SECONDS,
            new SynchronousQueue<>(),
            runnable -> {
                Thread thread = new Thread(runnable, "identity-owner-verification");
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());

    public IdentityOwnerEligibilityVerifier(
            JsonMapper mapper, @Value("${identity.management-uri:http://localhost:9000}") String configuredUri) {
        this.mapper = mapper;
        this.baseUri = trustedOrigin(configuredUri);
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public void verify(UUID ownerId, String delegatedAccessToken) {
        if (delegatedAccessToken == null || delegatedAccessToken.isBlank()) {
            throw new AccessDeniedException("Identity delegation is required.");
        }
        URI target = baseUri.resolve("/api/admin/administrators/" + ownerId);
        Future<Void> future;
        try {
            future = requests.submit(() -> {
                verifyResponse(target, delegatedAccessToken, ownerId);
                return null;
            });
        } catch (RejectedExecutionException rejected) {
            throw unavailable();
        }
        try {
            future.get(TOTAL_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException timeout) {
            future.cancel(true);
            throw unavailable();
        } catch (InterruptedException interrupted) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            throw unavailable();
        }
    }

    private void verifyResponse(URI target, String token, UUID expectedId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(target)
                .timeout(TOTAL_TIMEOUT)
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            int status = response.statusCode();
            if (status == 401) throw new OwnerDelegationRejectedException(Reason.UNAUTHENTICATED);
            if (status == 403) throw new OwnerDelegationRejectedException(Reason.FORBIDDEN);
            if (status == 404) throw ineligible();
            if (status != 200) throw unavailable();
            byte[] payload = bounded(body);
            AdministratorDetail detail;
            try {
                detail = mapper.readValue(payload, AdministratorDetail.class);
            } catch (Exception invalidPayload) {
                throw unavailable();
            }
            if (detail == null
                    || detail.id() == null
                    || detail.enabled() == null
                    || detail.roleCodes() == null
                    || detail.roleCodes().stream().anyMatch(Objects::isNull)) throw unavailable();
            if (!expectedId.equals(detail.id())) throw unavailable();
            if (!detail.enabled() || !detail.roleCodes().contains("SHOP_OWNER")) throw ineligible();
        }
    }

    private static byte[] bounded(InputStream stream) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int total = 0;
        int read;
        while ((read = stream.read(buffer)) != -1) {
            total += read;
            if (total > MAX_BODY_BYTES) throw unavailable();
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static URI trustedOrigin(String value) {
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Identity management URI must be a trusted HTTP origin.");
        }
        if (!uri.isAbsolute()
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || (uri.getPath() != null && !uri.getPath().isEmpty() && !"/".equals(uri.getPath()))
                || uri.getQuery() != null
                || uri.getFragment() != null
                || !List.of("http", "https").contains(uri.getScheme())) {
            throw new IllegalArgumentException("Identity management URI must be a trusted HTTP origin.");
        }
        return uri;
    }

    private static BusinessException ineligible() {
        return new BusinessException(ShopError.SHOP_OWNER_NOT_ELIGIBLE, "The selected account cannot own this Shop.");
    }

    private static BusinessException unavailable() {
        return new BusinessException(
                ShopError.SHOP_OWNER_VERIFICATION_UNAVAILABLE, "Owner verification is unavailable.");
    }

    @PreDestroy
    void close() {
        requests.shutdownNow();
    }

    private record AdministratorDetail(UUID id, Boolean enabled, List<String> roleCodes) {}
}
