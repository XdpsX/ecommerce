package com.ecommerce.api.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.product.dto.ProductGalleryRequest;
import com.ecommerce.api.product.dto.ProductGalleryRequest.Entry;
import com.ecommerce.api.product.dto.SkuImageRequest;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.PublicMediaImage;

@SpringBootTest
@Testcontainers
class ProductGalleryIT {
    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    ProductGalleryService gallery;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactions;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void clean() {
        jdbc.execute("TRUNCATE shops, categories CASCADE");
    }

    @Test
    void retainsIdsReordersReplacesAndPreservesNoOpAuditAndStaleConflict() {
        var f = fixture();
        assertThat(gallery.get(f.shop, f.product, f.actor).entries()).isEmpty();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        var saved = gallery.replaceVerified(
                f.shop,
                f.product,
                request(0, new Entry(null, a), new Entry(null, b)),
                f.actor,
                Map.of(a, image(a), b, image(b)));
        var first = saved.entries().getFirst();
        var second = saved.entries().getLast();
        var reordered = gallery.replaceVerified(
                f.shop, f.product, request(1, new Entry(second.id(), b), new Entry(first.id(), a)), f.actor, Map.of());
        assertThat(reordered.version()).isEqualTo(2);
        assertThat(reordered.entries()).extracting(e -> e.id()).containsExactly(second.id(), first.id());
        Object audit = jdbc.queryForObject("SELECT updated_at FROM products WHERE id = ?", Object.class, f.product);
        assertThat(gallery.replaceVerified(
                                f.shop,
                                f.product,
                                request(2, new Entry(second.id(), b), new Entry(first.id(), a)),
                                f.actor,
                                Map.of())
                        .version())
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT updated_at FROM products WHERE id = ?", Object.class, f.product))
                .isEqualTo(audit);
        assertCode(
                () -> gallery.replaceVerified(f.shop, f.product, request(1), f.actor, Map.of()),
                "PRODUCT_VERSION_CONFLICT");
        UUID replacement = UUID.randomUUID();
        var replaced = gallery.replaceVerified(
                f.shop,
                f.product,
                request(2, new Entry(second.id(), replacement), new Entry(first.id(), a)),
                f.actor,
                Map.of(replacement, image(replacement)));
        assertThat(replaced.entries().getFirst().id()).isEqualTo(second.id());
        assertThat(replaced.entries().getFirst().image().id()).isEqualTo(replacement);
    }

    @Test
    void clearsAllExplicitSkuPointersAndRejectsInvalidFullStateWithoutPartialWrites() {
        var f = fixture();
        UUID media = UUID.randomUUID();
        var saved = gallery.replaceVerified(
                f.shop, f.product, request(0, new Entry(null, media)), f.actor, Map.of(media, image(media)));
        UUID entry = saved.entries().getFirst().id();
        UUID sku = sku(f, "ONE");
        UUID otherSku = sku(f, "TWO");
        gallery.updateSkuImage(f.shop, f.product, sku, new SkuImageRequest(1L, entry), f.actor);
        gallery.updateSkuImage(f.shop, f.product, otherSku, new SkuImageRequest(2L, entry), f.actor);
        assertThat(gallery.updateSkuImage(f.shop, f.product, sku, new SkuImageRequest(3L, entry), f.actor)
                        .version())
                .isEqualTo(3);
        assertThat(gallery.get(f.shop, f.product, f.actor).entries().getFirst().skuReferenceCount())
                .isEqualTo(2);
        assertCode(
                () -> gallery.replaceVerified(f.shop, f.product, request(3), f.actor, Map.of()),
                "PRODUCT_GALLERY_ENTRY_IN_USE");
        UUID fresh = UUID.randomUUID();
        assertCode(
                () -> gallery.replaceVerified(
                        f.shop,
                        f.product,
                        request(3, new Entry(null, fresh), new Entry(UUID.randomUUID(), media)),
                        f.actor,
                        Map.of(fresh, image(fresh))),
                "VALIDATION_FAILED");
        assertThat(gallery.get(f.shop, f.product, f.actor).version()).isEqualTo(3);
        var cleared = gallery.replaceVerified(
                f.shop, f.product, new ProductGalleryRequest(3L, List.of(), List.of(entry)), f.actor, Map.of());
        assertThat(cleared.clearedSkuImageCount()).isEqualTo(2);
        assertThat(cleared.version()).isEqualTo(4);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM skus WHERE image_gallery_entry_id IS NOT NULL", Integer.class))
                .isZero();
        var other = fixture();
        assertCode(
                () -> gallery.updateSkuImage(
                        other.shop, other.product, sku, new SkuImageRequest(0L, null), other.actor),
                "SKU_NOT_FOUND");
        var reassigned = gallery.replaceVerified(
                other.shop,
                other.product,
                request(0, new Entry(null, media)),
                other.actor,
                Map.of(media, image(media)));
        UUID foreign = reassigned.entries().getFirst().id();
        assertCode(
                () -> gallery.replaceVerified(
                        f.shop, f.product, request(4, new Entry(foreign, media)), f.actor, Map.of()),
                "VALIDATION_FAILED");
        assertCode(
                () -> gallery.updateSkuImage(f.shop, f.product, sku, new SkuImageRequest(4L, foreign), f.actor),
                "VALIDATION_FAILED");
    }

    @Test
    void boundsGalleryAndRejectsDuplicateMediaAndEntryIdentities() {
        var f = fixture();
        var images =
                IntStream.range(0, 10).mapToObj(i -> image(UUID.randomUUID())).toList();
        var map = images.stream().collect(java.util.stream.Collectors.toMap(PublicMediaImage::id, i -> i));
        var saved = gallery.replaceVerified(
                f.shop,
                f.product,
                new ProductGalleryRequest(
                        0L, images.stream().map(i -> new Entry(null, i.id())).toList(), List.of()),
                f.actor,
                map);
        assertThat(saved.entries()).hasSize(10);
        var first = saved.entries().getFirst();
        assertCode(
                () -> gallery.replaceVerified(
                        f.shop,
                        f.product,
                        request(1, new Entry(first.id(), first.mediaId()), new Entry(first.id(), UUID.randomUUID())),
                        f.actor,
                        Map.of()),
                "VALIDATION_FAILED");
        assertCode(
                () -> gallery.replaceVerified(
                        f.shop,
                        f.product,
                        request(1, new Entry(first.id(), first.mediaId()), new Entry(null, first.mediaId())),
                        f.actor,
                        Map.of()),
                "VALIDATION_FAILED");
    }

    @Test
    void simultaneousMediaClaimsHaveOneGenericConflictAndRollbackLosingVersion() throws Exception {
        var one = fixture();
        var two = fixture();
        UUID media = UUID.randomUUID();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = List.of(one, two).stream()
                    .map(f -> executor.submit(() -> {
                        ready.countDown();
                        if (!start.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Start timed out");
                        try {
                            return (Object) gallery.replaceVerified(
                                    f.shop,
                                    f.product,
                                    request(0, new Entry(null, media)),
                                    f.actor,
                                    Map.of(media, image(media)));
                        } catch (BusinessException error) {
                            return (Object) error;
                        }
                    }))
                    .toList();
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            var results = List.of(
                    futures.getFirst().get(15, TimeUnit.SECONDS),
                    futures.getLast().get(15, TimeUnit.SECONDS));
            assertThat(results.stream().filter(BusinessException.class::isInstance))
                    .singleElement()
                    .satisfies(error ->
                            assertThat(((BusinessException) error).code()).isEqualTo("PRODUCT_GALLERY_MEDIA_IN_USE"));
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM product_gallery_entries WHERE media_id = ?", Integer.class, media))
                    .isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT sum(version) FROM products", Long.class))
                    .isEqualTo(1);
        } finally {
            start.countDown();
        }
    }

    private Fixture fixture() {
        var f = new Fixture(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        UUID category = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shops(id,owner_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,'Shop',?,now(),?,now(),?)",
                f.shop,
                f.actor,
                "shop-" + f.shop,
                f.actor,
                f.actor);
        jdbc.update(
                "INSERT INTO categories(id,name,slug,status,visibility,display_order,version,created_at,created_by,updated_at,updated_by) VALUES (?,'Category',?,'ACTIVE','PRIVATE',(SELECT coalesce(max(display_order),-1)+1 FROM categories WHERE parent_id IS NULL),0,now(),?,now(),?)",
                category,
                "cat-" + category,
                f.actor,
                f.actor);
        jdbc.update(
                "INSERT INTO products(id,shop_id,category_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,'Product',?,now(),?,now(),?)",
                f.product,
                f.shop,
                category,
                "product-" + f.product,
                f.actor,
                f.actor);
        return f;
    }

    private UUID sku(Fixture f, String code) {
        UUID id = UUID.randomUUID();
        UUID option = UUID.randomUUID();
        UUID value = UUID.randomUUID();
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.update(
                    "INSERT INTO variant_options(id,code,name,status,version,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,'ACTIVE',0,now(),?,now(),?)",
                    option,
                    "o" + option.toString().replace("-", "").substring(0, 20),
                    "Size " + option,
                    f.actor,
                    f.actor);
            jdbc.update(
                    "INSERT INTO variant_option_values(id,option_id,code,name,status,position,created_at,created_by,updated_at,updated_by) VALUES (?,?,'one','One','ACTIVE',0,now(),?,now(),?)",
                    value,
                    option,
                    f.actor,
                    f.actor);
            jdbc.update(
                    "INSERT INTO skus(id,shop_id,product_id,code,combination_key,status,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,?,?,'INACTIVE',now(),?,now(),?)",
                    id,
                    f.shop,
                    f.product,
                    code,
                    option + "=" + value,
                    f.actor,
                    f.actor);
            jdbc.update("INSERT INTO sku_option_values(sku_id,option_id,value_id) VALUES (?,?,?)", id, option, value);
        });
        return id;
    }

    private static ProductGalleryRequest request(long version, Entry... entries) {
        return new ProductGalleryRequest(version, List.of(entries), List.of());
    }

    private static PublicMediaImage image(UUID id) {
        return new PublicMediaImage(
                id,
                "https://res.cloudinary.com/test/image/upload/a.jpg",
                "https://res.cloudinary.com/test/image/upload/c_limit,h_96,w_96/a.jpg",
                "https://res.cloudinary.com/test/image/upload/c_limit,h_480,w_480/a.jpg");
    }

    private static void assertCode(Runnable action, String code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    private record Fixture(UUID actor, UUID shop, UUID product) {}
}
