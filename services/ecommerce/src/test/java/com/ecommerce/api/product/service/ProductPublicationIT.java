package com.ecommerce.api.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.product.dto.ProductGalleryRequest;
import com.ecommerce.api.product.dto.ProductOptionsRequest;
import com.ecommerce.api.product.dto.ProductPublicationRequest;
import com.ecommerce.api.product.dto.ProductPublicationStatus;
import com.ecommerce.api.product.dto.ProductUpdateRequest;
import com.ecommerce.api.product.dto.SkuImageRequest;
import com.ecommerce.api.product.dto.SkuPriceRequest;
import com.ecommerce.api.product.dto.SkuUpdateRequest;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.PublicMediaImage;
import com.ecommerce.api.shared.model.Status;

@SpringBootTest
@Testcontainers
class ProductPublicationIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    org.springframework.transaction.PlatformTransactionManager transactions;

    @Autowired
    ProductPublicationService publications;

    @Autowired
    ProductService products;

    @Autowired
    ProductOptionsService options;

    @Autowired
    SkuService skus;

    @Autowired
    SkuPricingService pricing;

    @MockitoSpyBean
    ProductRepository repository;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void clean() {
        jdbc.execute("TRUNCATE shops, categories, brands, variant_options RESTART IDENTITY CASCADE");
    }

    @Autowired
    ProductGalleryService gallery;

    @Test
    void galleryAndPublicationAndSkuImageSerializeInBothOrders() throws Exception {
        var f = fixture(1);
        UUID media = UUID.randomUUID();
        UUID sku = f.skus().getFirst();
        var image = new PublicMediaImage(media, "original", "small", "preview");
        var add = new ProductGalleryRequest(0L, List.of(new ProductGalleryRequest.Entry(null, media)), List.of());
        var addFirst = race(
                f,
                () -> gallery.replaceVerified(f.shop(), f.product(), add, f.owner(), Map.of(media, image)),
                () -> change(f, 0, ProductPublicationStatus.PUBLISHED));
        assertCode(addFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        var entry = gallery.get(f.shop(), f.product(), f.owner()).entries().getFirst();
        assertThat(products.get(f.shop(), f.product(), f.owner()).coverImage()).isEqualTo(image);
        assertThat(skus.get(f.shop(), f.product(), sku, f.owner()).image()).isEqualTo(image);
        var publishFirst = race(
                f,
                () -> change(f, 1, ProductPublicationStatus.PUBLISHED),
                () -> gallery.replaceVerified(
                        f.shop(),
                        f.product(),
                        new ProductGalleryRequest(1L, List.of(), List.of()),
                        f.owner(),
                        Map.of()));
        assertCode(publishFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        var assignFirst = race(
                f,
                () -> gallery.updateSkuImage(
                        f.shop(), f.product(), sku, new SkuImageRequest(2L, entry.id()), f.owner()),
                () -> gallery.replaceVerified(
                        f.shop(),
                        f.product(),
                        new ProductGalleryRequest(2L, List.of(), List.of()),
                        f.owner(),
                        Map.of()));
        assertCode(assignFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        assertThat(skus.get(f.shop(), f.product(), sku, f.owner()).imageGalleryEntryId())
                .isEqualTo(entry.id());
        var removeFirst = race(
                f,
                () -> gallery.replaceVerified(
                        f.shop(),
                        f.product(),
                        new ProductGalleryRequest(3L, List.of(), List.of(entry.id())),
                        f.owner(),
                        Map.of()),
                () -> gallery.updateSkuImage(
                        f.shop(), f.product(), sku, new SkuImageRequest(3L, entry.id()), f.owner()));
        assertCode(removeFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        var cleared = skus.get(f.shop(), f.product(), sku, f.owner());
        assertThat(cleared.version()).isEqualTo(4);
        assertThat(cleared.imageGalleryEntryId()).isNull();
        assertThat(cleared.image()).isNull();
        assertThat(publications.get(f.shop(), f.product(), f.owner()).publicationStatus())
                .isEqualTo(ProductPublicationStatus.PUBLISHED);
    }

    @Test
    void transitionsPreserveDataAndNoOpAuditWithExplicitRestoreAndZeroPrice() {
        Fixture f = fixture(1);
        var draft = publications.get(f.shop(), f.product(), f.owner());
        assertThat(draft.publicationStatus()).isEqualTo(ProductPublicationStatus.DRAFT);
        assertThat(draft.publicationBlockers()).isEmpty();
        var published = change(f, 0, ProductPublicationStatus.PUBLISHED);
        assertThat(published.version()).isEqualTo(1);
        assertThat(published.effectivelyVisible()).isFalse();
        var audit = jdbc.queryForMap("SELECT updated_at, updated_by FROM products WHERE id = ?", f.product());
        assertThat(change(f, 1, ProductPublicationStatus.PUBLISHED)).isEqualTo(published);
        assertThat(jdbc.queryForMap("SELECT updated_at, updated_by FROM products WHERE id = ?", f.product()))
                .isEqualTo(audit);
        fails(() -> change(f, 0, ProductPublicationStatus.PUBLISHED), "PRODUCT_VERSION_CONFLICT");
        assertThat(change(f, 1, ProductPublicationStatus.DRAFT).version()).isEqualTo(2);
        assertThat(change(f, 2, ProductPublicationStatus.ARCHIVED).version()).isEqualTo(3);
        assertThat(change(f, 3, ProductPublicationStatus.ARCHIVED).version()).isEqualTo(3);
        fails(() -> change(f, 3, ProductPublicationStatus.PUBLISHED), "PRODUCT_PUBLICATION_TRANSITION_INVALID");
        assertThat(change(f, 3, ProductPublicationStatus.DRAFT).version()).isEqualTo(4);
        assertThat(change(f, 4, ProductPublicationStatus.PUBLISHED).version()).isEqualTo(5);
        assertThat(change(f, 5, ProductPublicationStatus.ARCHIVED).version()).isEqualTo(6);
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM skus WHERE product_id = ? AND status = 'ACTIVE' AND base_price = 0",
                        Long.class,
                        f.product()))
                .isEqualTo(1);
    }

    @Test
    void prerequisitesUseCompatibleActivePricedSkusAndIgnoreInactiveDefinitionsAndMasters() {
        Fixture f = fixture(0);
        assertThat(publications.get(f.shop(), f.product(), f.owner()).publicationBlockers())
                .containsExactly("NO_ACTIVE_PRICED_SKU");
        fails(() -> change(f, 0, ProductPublicationStatus.PUBLISHED), "PRODUCT_PUBLICATION_BLOCKED");
        UUID sku = addSku(f, 0);
        jdbc.update("UPDATE skus SET status = 'INACTIVE', base_price = NULL WHERE id = ?", sku);
        fails(() -> change(f, 0, ProductPublicationStatus.PUBLISHED), "PRODUCT_PUBLICATION_BLOCKED");
        jdbc.update("UPDATE skus SET base_price = 0 WHERE id = ?", sku);
        fails(() -> change(f, 0, ProductPublicationStatus.PUBLISHED), "PRODUCT_PUBLICATION_BLOCKED");
        jdbc.update("UPDATE skus SET status = 'ACTIVE' WHERE id = ?", sku);
        jdbc.update("DELETE FROM product_options WHERE product_id = ?", f.product());
        fails(() -> change(f, 0, ProductPublicationStatus.PUBLISHED), "PRODUCT_PUBLICATION_BLOCKED");
        jdbc.update("INSERT INTO product_options VALUES (?, ?, 0)", f.product(), f.option());
        jdbc.update("UPDATE variant_options SET status = 'INACTIVE' WHERE id = ?", f.option());
        jdbc.update("UPDATE variant_option_values SET status = 'INACTIVE' WHERE option_id = ?", f.option());
        jdbc.update("UPDATE categories SET status = 'INACTIVE', visibility = 'PRIVATE' WHERE id = ?", f.category());
        assertThat(change(f, 0, ProductPublicationStatus.PUBLISHED).publicationBlockers())
                .isEmpty();
    }

    @Test
    void derivesVisibilityFromShopWithoutChangingProductOrAddingShopPublishGate() {
        Fixture f = fixture(1);
        change(f, 0, ProductPublicationStatus.PUBLISHED);
        jdbc.update("UPDATE shops SET status = 'ACTIVE', visibility = 'PUBLIC' WHERE id = ?", f.shop());
        assertThat(publications.get(f.shop(), f.product(), f.owner()).effectivelyVisible())
                .isTrue();
        jdbc.update("UPDATE shops SET visibility = 'PRIVATE' WHERE id = ?", f.shop());
        var hidden = publications.get(f.shop(), f.product(), f.owner());
        assertThat(hidden.effectivelyVisible()).isFalse();
        assertThat(hidden.version()).isEqualTo(1);
        assertThat(hidden.publicationStatus()).isEqualTo(ProductPublicationStatus.PUBLISHED);
        fails(() -> publications.get(f.shop(), f.product(), UUID.randomUUID()), "SHOP_NOT_FOUND");
        fails(() -> publications.get(f.shop(), UUID.randomUUID(), f.owner()), "PRODUCT_NOT_FOUND");
    }

    @Test
    void guardsLastSkuButAllowsBarcodePriceAndArchivedEdits() {
        Fixture f = fixture(2);
        change(f, 0, ProductPublicationStatus.PUBLISHED);
        UUID first = f.skus().getFirst();
        UUID second = f.skus().getLast();
        assertThat(deactivate(f, first, 1).version()).isEqualTo(2);
        fails(() -> deactivate(f, second, 2), "PRODUCT_LAST_ACTIVE_SKU");
        assertThat(skus.update(
                                f.shop(),
                                f.product(),
                                second,
                                new SkuUpdateRequest(2L, "barcode", Status.ACTIVE),
                                f.owner())
                        .version())
                .isEqualTo(3);
        fails(
                () -> pricing.update(
                        f.shop(), f.product(), second, new SkuPriceRequest(3L, null, null, null, null), f.owner()),
                "SKU_PRICE_REQUIRED");
        assertThat(pricing.update(
                                f.shop(),
                                f.product(),
                                second,
                                new SkuPriceRequest(3L, "100", null, null, null),
                                f.owner())
                        .version())
                .isEqualTo(4);
        fails(
                () -> options.update(f.shop(), f.product(), new ProductOptionsRequest(4L, List.of()), f.owner()),
                "SKU_CONFIGURATION_CONFLICT");
        change(f, 4, ProductPublicationStatus.ARCHIVED);
        assertThat(deactivate(f, second, 5).version()).isEqualTo(6);
        fails(
                () -> options.update(f.shop(), f.product(), new ProductOptionsRequest(6L, List.of()), f.owner()),
                "SKU_CONFIGURATION_CONFLICT");
        assertThat(products.update(
                                f.shop(),
                                f.product(),
                                new ProductUpdateRequest("Archived edit", "product", null, f.category(), null, 6L),
                                f.owner())
                        .version())
                .isEqualTo(7);
    }

    @Test
    void publishAndDeactivateSerializeInBothLockOrders() throws Exception {
        Fixture f = fixture(1);
        var publishFirst = race(
                f,
                () -> change(f, 0, ProductPublicationStatus.PUBLISHED),
                () -> deactivate(f, f.skus().getFirst(), 0));
        assertThat(publishFirst.getFirst()).isInstanceOf(com.ecommerce.api.product.dto.ProductPublicationView.class);
        assertCode(publishFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        fails(() -> deactivate(f, f.skus().getFirst(), 1), "PRODUCT_LAST_ACTIVE_SKU");
        change(f, 1, ProductPublicationStatus.DRAFT);
        var deactivateFirst = race(
                f, () -> deactivate(f, f.skus().getFirst(), 2), () -> change(f, 2, ProductPublicationStatus.PUBLISHED));
        assertThat(deactivateFirst.getFirst()).isInstanceOf(com.ecommerce.api.product.dto.SkuView.class);
        assertCode(deactivateFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        fails(() -> change(f, 3, ProductPublicationStatus.PUBLISHED), "PRODUCT_PUBLICATION_BLOCKED");
    }

    @Test
    void concurrentDeactivationsPreserveOneSkuAndStaleMetadataCannotOverwritePublication() throws Exception {
        Fixture f = fixture(2);
        change(f, 0, ProductPublicationStatus.PUBLISHED);
        var outcomes = race(
                f,
                () -> deactivate(f, f.skus().getFirst(), 1),
                () -> deactivate(f, f.skus().getLast(), 1));
        assertCode(outcomes.getLast(), "PRODUCT_VERSION_CONFLICT");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM skus WHERE product_id = ? AND status = 'ACTIVE'",
                        Long.class,
                        f.product()))
                .isEqualTo(1);
        fails(() -> deactivate(f, f.skus().getLast(), 2), "PRODUCT_LAST_ACTIVE_SKU");
        var metadataRace = race(
                f,
                () -> change(f, 2, ProductPublicationStatus.DRAFT),
                () -> products.update(
                        f.shop(),
                        f.product(),
                        new ProductUpdateRequest("Changed", "product", null, f.category(), null, 2L),
                        f.owner()));
        assertCode(metadataRace.getLast(), "PRODUCT_VERSION_CONFLICT");
        assertThat(publications.get(f.shop(), f.product(), f.owner()).version()).isEqualTo(3);
        assertThat(products.get(f.shop(), f.product(), f.owner()).name()).isEqualTo("Product");
    }

    @Test
    void publicationAndConfigurationShareTheRootBeforeChangingDimensions() throws Exception {
        Fixture f = fixture(1);
        var outcomes = race(
                f,
                () -> change(f, 0, ProductPublicationStatus.PUBLISHED),
                () -> options.update(f.shop(), f.product(), new ProductOptionsRequest(0L, List.of()), f.owner()));
        assertCode(outcomes.getLast(), "PRODUCT_VERSION_CONFLICT");
        fails(
                () -> options.update(f.shop(), f.product(), new ProductOptionsRequest(1L, List.of()), f.owner()),
                "SKU_CONFIGURATION_CONFLICT");
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM product_options WHERE product_id = ?", Long.class, f.product()))
                .isEqualTo(1);
        change(f, 1, ProductPublicationStatus.DRAFT);
        deactivate(f, f.skus().getFirst(), 2);
        var configurationFirst = race(
                f,
                () -> options.update(f.shop(), f.product(), new ProductOptionsRequest(3L, List.of()), f.owner()),
                () -> change(f, 3, ProductPublicationStatus.PUBLISHED));
        assertCode(configurationFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        fails(() -> change(f, 4, ProductPublicationStatus.PUBLISHED), "PRODUCT_PUBLICATION_BLOCKED");
    }

    @Test
    void priceAndStatusShareTheRootInBothOrders() throws Exception {
        Fixture f = fixture(1);
        UUID sku = f.skus().getFirst();
        var priceFirst = race(
                f,
                () -> pricing.update(
                        f.shop(), f.product(), sku, new SkuPriceRequest(0L, "100", null, null, null), f.owner()),
                () -> deactivate(f, sku, 0));
        assertCode(priceFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        assertThat(jdbc.queryForObject("SELECT base_price FROM skus WHERE id = ?", Long.class, sku))
                .isEqualTo(100);
        var statusFirst = race(
                f,
                () -> deactivate(f, sku, 1),
                () -> pricing.update(
                        f.shop(), f.product(), sku, new SkuPriceRequest(1L, null, null, null, null), f.owner()));
        assertCode(statusFirst.getLast(), "PRODUCT_VERSION_CONFLICT");
        assertThat(pricing.update(
                                f.shop(), f.product(), sku, new SkuPriceRequest(2L, null, null, null, null), f.owner())
                        .version())
                .isEqualTo(3);
    }

    @Test
    void commitFailureRollsBackPublicationAndAudit() {
        Fixture f = fixture(1);
        var before = jdbc.queryForMap("SELECT version, updated_at, updated_by FROM products WHERE id = ?", f.product());
        jdbc.execute(
                "CREATE FUNCTION reject_publication_commit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'test commit rejection' USING ERRCODE = '23514'; END $$");
        jdbc.execute(
                "CREATE CONSTRAINT TRIGGER publication_commit_test AFTER UPDATE ON products DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reject_publication_commit()");
        try {
            assertThatThrownBy(() -> change(f, 0, ProductPublicationStatus.PUBLISHED))
                    .isInstanceOf(RuntimeException.class);
            assertThat(jdbc.queryForMap(
                            "SELECT version, updated_at, updated_by FROM products WHERE id = ?", f.product()))
                    .isEqualTo(before);
            assertThat(publications.get(f.shop(), f.product(), f.owner()).publicationStatus())
                    .isEqualTo(ProductPublicationStatus.DRAFT);
        } finally {
            jdbc.execute("DROP TRIGGER publication_commit_test ON products");
            jdbc.execute("DROP FUNCTION reject_publication_commit()");
        }
    }

    @Test
    void rootContentionHasTheExistingBoundedLockTimeout() throws Exception {
        Fixture f = fixture(1);
        try (var connection = jdbc.getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.prepareStatement("SELECT id FROM products WHERE id = ? FOR UPDATE")) {
                statement.setObject(1, f.product());
                statement.executeQuery().close();
            }
            try {
                assertThatThrownBy(() -> change(f, 0, ProductPublicationStatus.PUBLISHED))
                        .satisfies(error -> {
                            Throwable cause = error;
                            while (cause != null && !(cause instanceof java.sql.SQLException)) cause = cause.getCause();
                            assertThat(cause)
                                    .isInstanceOfSatisfying(
                                            java.sql.SQLException.class,
                                            sql -> assertThat(sql.getSQLState()).isEqualTo("55P03"));
                        });
            } finally {
                connection.rollback();
            }
        }
        assertThat(change(f, 0, ProductPublicationStatus.PUBLISHED).version()).isEqualTo(1);
    }

    private List<Object> race(Fixture f, Supplier<?> first, Supplier<?> second) throws Exception {
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger order = new AtomicInteger();
        doAnswer(invocation -> {
                    int position = order.getAndIncrement();
                    Object result = invocation.callRealMethod();
                    if (position == 0) {
                        locked.countDown();
                        if (!release.await(5, TimeUnit.SECONDS))
                            throw new IllegalStateException("Root lock barrier timed out");
                    }
                    return result;
                })
                .when(repository)
                .lockScoped(any(), any());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var winner = pool.submit(() -> outcome(first));
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            var waiter = pool.submit(() -> outcome(second));
            long deadline = System.nanoTime() + Duration.ofSeconds(1).toNanos();
            boolean waiting = false;
            while (!waiting && System.nanoTime() < deadline) {
                waiting = Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE datname = current_database() AND cardinality(pg_blocking_pids(pid)) > 0)",
                        Boolean.class));
                Thread.onSpinWait();
            }
            assertThat(waiting)
                    .as("second command reached PostgreSQL root lock wait")
                    .isTrue();
            release.countDown();
            return List.of(winner.get(10, TimeUnit.SECONDS), waiter.get(10, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            org.mockito.Mockito.doCallRealMethod().when(repository).lockScoped(any(), any());
        }
    }

    private static Object outcome(Supplier<?> operation) {
        try {
            return operation.get();
        } catch (RuntimeException exception) {
            return exception;
        }
    }

    private com.ecommerce.api.product.dto.ProductPublicationView change(
            Fixture f, long version, ProductPublicationStatus target) {
        return publications.update(f.shop(), f.product(), new ProductPublicationRequest(version, target), f.owner());
    }

    private com.ecommerce.api.product.dto.SkuView deactivate(Fixture f, UUID sku, long version) {
        return skus.update(f.shop(), f.product(), sku, new SkuUpdateRequest(version, null, Status.INACTIVE), f.owner());
    }

    private static void fails(org.assertj.core.api.ThrowableAssert.ThrowingCallable operation, String code) {
        assertThatThrownBy(operation)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(code));
    }

    private static void assertCode(Object result, String code) {
        assertThat(result)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(code));
    }

    private Fixture fixture(int skuCount) {
        UUID owner = UUID.randomUUID(),
                shop = UUID.randomUUID(),
                product = UUID.randomUUID(),
                category = UUID.randomUUID(),
                option = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shops(id,owner_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,'Shop',?,now(),?,now(),?)",
                shop,
                owner,
                "shop-" + shop,
                owner,
                owner);
        jdbc.update(
                "INSERT INTO categories(id,name,slug,status,visibility,display_order,version,created_at,created_by,updated_at,updated_by) VALUES (?,'Category',?,'ACTIVE','PRIVATE',0,0,now(),?,now(),?)",
                category,
                "category-" + category,
                owner,
                owner);
        jdbc.update(
                "INSERT INTO products(id,shop_id,category_id,name,slug,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,'Product','product',now(),?,now(),?)",
                product,
                shop,
                category,
                owner,
                owner);
        jdbc.update(
                "INSERT INTO variant_options(id,code,name,status,created_at,created_by,updated_at,updated_by) VALUES (?,'color','Color','ACTIVE',now(),?,now(),?)",
                option,
                owner,
                owner);
        jdbc.update("INSERT INTO product_options VALUES (?,?,0)", product, option);
        var f = new Fixture(owner, shop, product, category, option, new java.util.ArrayList<>());
        for (int i = 0; i < skuCount; i++) f.skus().add(addSku(f, i));
        return f;
    }

    private UUID addSku(Fixture f, int index) {
        UUID sku = UUID.randomUUID(), value = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO variant_option_values(id,option_id,code,name,status,position,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,?,'ACTIVE',?,now(),?,now(),?)",
                value,
                f.option(),
                "color_" + index,
                "Color " + index,
                index,
                f.owner(),
                f.owner());
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(ignored -> {
            jdbc.update(
                    "INSERT INTO skus(id,shop_id,product_id,code,combination_key,status,base_price,created_at,created_by,updated_at,updated_by) VALUES (?,?,?,?,?,'ACTIVE',0,now(),?,now(),?)",
                    sku,
                    f.shop(),
                    f.product(),
                    "SKU-" + index,
                    f.option() + "=" + value,
                    f.owner(),
                    f.owner());
            jdbc.update("INSERT INTO sku_option_values VALUES (?,?,?)", sku, f.option(), value);
        });
        return sku;
    }

    private record Fixture(UUID owner, UUID shop, UUID product, UUID category, UUID option, List<UUID> skus) {}
}
