package com.ecommerce.api.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.product.adapter.http.ProductMediaClient;
import com.ecommerce.api.product.dto.ProductGalleryRequest;
import com.ecommerce.api.product.dto.ProductGalleryRequest.Entry;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.MediaDependencyException;
import com.ecommerce.api.shared.model.PublicMediaImage;

/** Local transaction/preflight integration with a mocked Media-client boundary. */
@SpringBootTest
@Testcontainers
class ProductMediaAssignmentIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    ProductGalleryService gallery;

    @Autowired
    JdbcTemplate jdbc;

    @MockitoBean
    ProductMediaClient media;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void clean() {
        jdbc.execute("TRUNCATE shops, categories CASCADE");
        reset(media);
    }

    @Test
    void verifiesOutsideTransactionAndReusesSnapshotsForRetainReorderAndRemovalDuringOutage() {
        var f = fixture();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        List<Duration> deadlines = new ArrayList<>();
        when(media.requireShopReadyImage(eq(f.shop), any(), eq("token"), any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            assertThat(call.getArgument(3, Duration.class))
                    .isGreaterThan(Duration.ZERO)
                    .isLessThanOrEqualTo(Duration.ofSeconds(5));
            deadlines.add(call.getArgument(3));
            return image(call.getArgument(1));
        });
        var saved = gallery.update(
                f.shop, f.product, request(0, new Entry(null, first), new Entry(null, second)), f.actor, "token");
        assertThat(deadlines).hasSize(2);
        assertThat(deadlines.getLast()).isLessThan(deadlines.getFirst());
        reset(media);
        when(media.requireShopReadyImage(any(), any(), any(), any())).thenThrow(new MediaDependencyException());
        var a = saved.entries().getFirst();
        var b = saved.entries().getLast();
        var reordered = gallery.update(
                f.shop, f.product, request(1, new Entry(b.id(), second), new Entry(a.id(), first)), f.actor, "token");
        assertThat(reordered.version()).isEqualTo(2);
        assertThat(gallery.update(
                                f.shop,
                                f.product,
                                request(2, new Entry(b.id(), second), new Entry(a.id(), first)),
                                f.actor,
                                "token")
                        .version())
                .isEqualTo(2);
        assertThat(gallery.update(f.shop, f.product, request(2), f.actor, "token")
                        .entries())
                .isEmpty();
        verifyNoInteractions(media);
    }

    @Test
    void versionChangeAfterVerificationConflictsWithoutWritingAnyGalleryEntries() {
        var f = fixture();
        UUID id = UUID.randomUUID();
        when(media.requireShopReadyImage(eq(f.shop), eq(id), eq("token"), any()))
                .thenAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    jdbc.update("UPDATE products SET version=version+1 WHERE id=?", f.product);
                    return image(id);
                });
        assertThatThrownBy(() -> gallery.update(f.shop, f.product, request(0, new Entry(null, id)), f.actor, "token"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo("PRODUCT_VERSION_CONFLICT"));
        assertThat(gallery.get(f.shop, f.product, f.actor).entries()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT version FROM products WHERE id=?", Long.class, f.product))
                .isEqualTo(1);
    }

    @Test
    void ownershipAndStaleVersionRejectBeforeRemoteLookupAndDependencyFailureKeepsDraft() {
        var f = fixture();
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() ->
                        gallery.update(f.shop, f.product, request(0, new Entry(null, id)), UUID.randomUUID(), "token"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> gallery.update(f.shop, f.product, request(1, new Entry(null, id)), f.actor, "token"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo("PRODUCT_VERSION_CONFLICT"));
        verifyNoInteractions(media);
        when(media.requireShopReadyImage(eq(f.shop), eq(id), eq("token"), any()))
                .thenThrow(new MediaDependencyException());
        assertThatThrownBy(() -> gallery.update(f.shop, f.product, request(0, new Entry(null, id)), f.actor, "token"))
                .isInstanceOf(MediaDependencyException.class);
        assertThat(gallery.get(f.shop, f.product, f.actor).version()).isZero();
        assertThat(gallery.get(f.shop, f.product, f.actor).entries()).isEmpty();
    }

    private Fixture fixture() {
        var f = new Fixture(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        UUID category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shops(id,owner_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,'Shop',?,now(),?,now(),?)",
                f.shop,
                f.actor,
                "assignment-" + f.shop,
                f.actor,
                f.actor);
        jdbc.update(
                "INSERT INTO categories(id,name,slug,status,visibility,display_order,version,created_at,created_by,updated_at,updated_by) VALUES (?,'Category',?,'ACTIVE','PRIVATE',0,0,now(),?,now(),?)",
                category,
                "assignment-" + category,
                f.actor,
                f.actor);
        jdbc.update(
                "INSERT INTO products(id,shop_id,category_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,'Product',?,now(),?,now(),?)",
                f.product,
                f.shop,
                category,
                "assignment-" + f.product,
                f.actor,
                f.actor);
        return f;
    }

    private static ProductGalleryRequest request(long version, Entry... entries) {
        return new ProductGalleryRequest(version, List.of(entries), List.of());
    }

    private static PublicMediaImage image(UUID id) {
        return new PublicMediaImage(
                id,
                "https://res.cloudinary.com/test/image/upload/a.png",
                "https://res.cloudinary.com/test/image/upload/c_limit,h_96,w_96/a.png",
                "https://res.cloudinary.com/test/image/upload/c_limit,h_480,w_480/a.png");
    }

    private record Fixture(UUID shop, UUID product, UUID actor) {}
}
