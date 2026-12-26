package com.ecommerce.api.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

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

import com.ecommerce.api.brand.application.exception.BrandError;
import com.ecommerce.api.brand.application.model.BrandCreateRequest;
import com.ecommerce.api.brand.application.model.BrandLogoAction;
import com.ecommerce.api.brand.application.model.BrandUpdateRequest;
import com.ecommerce.api.brand.application.service.BrandService;
import com.ecommerce.api.category.application.exception.CategoryError;
import com.ecommerce.api.category.application.model.CategoryCreateRequest;
import com.ecommerce.api.category.application.model.CategoryImageAction;
import com.ecommerce.api.category.application.model.CategoryUpdateRequest;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.product.dto.ProductCreateRequest;
import com.ecommerce.api.product.dto.ProductListQuery;
import com.ecommerce.api.product.dto.ProductNameQuery;
import com.ecommerce.api.product.dto.ProductOptionsRequest;
import com.ecommerce.api.product.dto.ProductUpdateRequest;
import com.ecommerce.api.product.dto.SkuBatchCreateRequest;
import com.ecommerce.api.product.dto.SkuPriceRequest;
import com.ecommerce.api.product.dto.SkuUpdateRequest;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.variantoption.application.model.VariantOptionCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionUpdateRequest;
import com.ecommerce.api.variantoption.application.service.VariantOptionService;

@SpringBootTest
@Testcontainers
class ProductManagementIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ProductService products;

    @Autowired
    ProductOptionsService productOptions;

    @Autowired
    SkuService skuService;

    @Autowired
    SkuPricingService skuPricing;

    @Autowired
    VariantOptionService variantOptions;

    @Autowired
    CategoryService categories;

    @Autowired
    BrandService brands;

    @MockitoSpyBean
    ProductRepository productRepository;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void clearProductsBeforeCatalog() {
        jdbc.execute(
                "TRUNCATE TABLE sku_option_values, skus, product_options, products, variant_option_values, variant_options, brands, categories, shops RESTART IDENTITY CASCADE");
        jdbc.update("UPDATE category_structure_state SET revision = 0 WHERE singleton_id = 1");
    }

    @Test
    void configuresOrderedDimensionsRetainsInactiveDefinitionsAndBlocksChangesWithActiveSkus() {
        Fixture fixture = fixture();
        var product = products.create(
                fixture.shopId(),
                new ProductCreateRequest("Options product", "options-product", null, fixture.categoryId(), null),
                fixture.ownerId());
        UUID actor = fixture.ownerId();
        var first = variantOptions.create(option("Color", Status.ACTIVE), actor);
        var retainedInactive = variantOptions.create(option("Size", Status.ACTIVE), actor);

        var configured = productOptions.update(
                fixture.shopId(),
                product.id(),
                new ProductOptionsRequest(0L, List.of(first.id(), retainedInactive.id())),
                actor);
        assertThat(configured.version()).isEqualTo(1L);
        assertThat(configured.options()).extracting("id").containsExactly(first.id(), retainedInactive.id());

        variantOptions.update(
                retainedInactive.id(), new VariantOptionUpdateRequest("Size", Status.INACTIVE, 0L), actor);
        var unchanged = productOptions.update(
                fixture.shopId(),
                product.id(),
                new ProductOptionsRequest(1L, List.of(first.id(), retainedInactive.id())),
                actor);
        assertThat(unchanged.version()).isEqualTo(1L);
        var added = variantOptions.create(option("Material", Status.ACTIVE), actor);
        var expanded = productOptions.update(
                fixture.shopId(),
                product.id(),
                new ProductOptionsRequest(1L, List.of(first.id(), retainedInactive.id(), added.id())),
                actor);
        assertThat(expanded.version()).isEqualTo(2L);
        assertThat(expanded.options()).extracting("id").containsExactly(first.id(), retainedInactive.id(), added.id());

        Instant now = Instant.now();
        UUID skuId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO skus(id, shop_id, product_id, code, combination_key, status, base_price, created_at, created_by, updated_at, updated_by) VALUES (?, ?, ?, 'ACTIVE-SKU', '', 'ACTIVE', 100, ?, ?, ?, ?)",
                skuId,
                fixture.shopId(),
                product.id(),
                java.sql.Timestamp.from(now),
                actor,
                java.sql.Timestamp.from(now),
                actor);
        assertThatThrownBy(() -> productOptions.update(
                        fixture.shopId(), product.id(), new ProductOptionsRequest(2L, List.of(first.id())), actor))
                .isInstanceOf(BusinessException.class)
                .satisfies(error ->
                        assertThat(((BusinessException) error).code()).isEqualTo("SKU_CONFIGURATION_CONFLICT"));
        assertThat(productOptions
                        .update(
                                fixture.shopId(),
                                product.id(),
                                new ProductOptionsRequest(2L, List.of(first.id(), retainedInactive.id(), added.id())),
                                actor)
                        .version())
                .isEqualTo(2L);
    }

    @Test
    void createsSimpleSkuSetsExactPriceActivatesAndProjectsItsRange() {
        Fixture fixture = fixture();
        var product = products.create(
                fixture.shopId(),
                new ProductCreateRequest("Simple item", "simple-item", null, fixture.categoryId(), null),
                fixture.ownerId());
        var batch = skuService.createBatch(
                fixture.shopId(),
                product.id(),
                new SkuBatchCreateRequest(
                        0L, List.of(new SkuBatchCreateRequest.Item(" SKU-1 ", " 000012 ", List.of()))),
                fixture.ownerId());

        assertThat(batch.version()).isEqualTo(1L);
        assertThat(batch.content()).singleElement().satisfies(sku -> {
            assertThat(sku.code()).isEqualTo("SKU-1");
            assertThat(sku.barcode()).isEqualTo("000012");
            assertThat(sku.status()).isEqualTo(Status.INACTIVE);
            assertThat(sku.basePrice()).isNull();
        });
        UUID skuId = batch.content().getFirst().id();
        var priced = skuPricing.update(
                fixture.shopId(),
                product.id(),
                skuId,
                new SkuPriceRequest(1L, "0", null, null, null),
                fixture.ownerId());
        assertThat(priced.version()).isEqualTo(2L);
        assertThat(priced.basePrice()).isEqualTo("0");
        var active = skuService.update(
                fixture.shopId(),
                product.id(),
                skuId,
                new SkuUpdateRequest(2L, "000012", Status.ACTIVE),
                fixture.ownerId());
        assertThat(active.status()).isEqualTo(Status.ACTIVE);
        assertThat(active.version()).isEqualTo(3L);
        assertThat(products.get(fixture.shopId(), product.id(), fixture.ownerId())
                        .priceRange())
                .extracting("min", "max", "currency")
                .containsExactly("0", "0", "VND");
        Instant saleStart = Instant.now().minusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Instant saleEnd = Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var sale = skuPricing.update(
                fixture.shopId(),
                product.id(),
                skuId,
                new SkuPriceRequest(3L, "100", "50", saleStart, saleEnd),
                fixture.ownerId());
        assertThat(sale.version()).isEqualTo(4L);
        assertThat(sale.effectivePrice()).isEqualTo("50");
        assertThat(sale.saleState()).isEqualTo("ACTIVE");
        assertThat(products.get(fixture.shopId(), product.id(), fixture.ownerId())
                        .priceRange())
                .extracting("min", "max")
                .containsExactly("50", "50");
        var saleRemoved = skuPricing.update(
                fixture.shopId(),
                product.id(),
                skuId,
                new SkuPriceRequest(4L, "100", null, null, null),
                fixture.ownerId());
        assertThat(saleRemoved.effectivePrice()).isEqualTo("100");
        assertThat(saleRemoved.saleState()).isEqualTo("NONE");
        assertThatThrownBy(() -> skuService.createBatch(
                        fixture.shopId(),
                        product.id(),
                        new SkuBatchCreateRequest(
                                5L, List.of(new SkuBatchCreateRequest.Item("SKU-1", null, List.of()))),
                        fixture.ownerId()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo("SKU_CODE_CONFLICT"));
        assertThat(products.get(fixture.shopId(), product.id(), fixture.ownerId())
                        .version())
                .isEqualTo(5L);
    }

    @Test
    void createsMultipleValuesForTheSameConfiguredOptionInOneBatch() {
        Fixture fixture = fixture();
        var product = products.create(
                fixture.shopId(),
                new ProductCreateRequest("Color item", "color-item", null, fixture.categoryId(), null),
                fixture.ownerId());
        var option = variantOptions.create(option("Color", Status.ACTIVE), fixture.ownerId());
        var redRequest = value("Red", 0L);
        redRequest.setStatus(Status.ACTIVE);
        var blueRequest = value("Blue", 1L);
        blueRequest.setStatus(Status.ACTIVE);
        var red = variantOptions.createValue(option.id(), redRequest, fixture.ownerId());
        var blue = variantOptions.createValue(option.id(), blueRequest, fixture.ownerId());
        productOptions.update(
                fixture.shopId(), product.id(), new ProductOptionsRequest(0L, List.of(option.id())), fixture.ownerId());

        var batch = skuService.createBatch(
                fixture.shopId(),
                product.id(),
                new SkuBatchCreateRequest(
                        1L,
                        List.of(
                                new SkuBatchCreateRequest.Item(
                                        "COLOR-RED",
                                        null,
                                        List.of(new SkuBatchCreateRequest.Selection(
                                                option.id(),
                                                red.values().getFirst().id()))),
                                new SkuBatchCreateRequest.Item(
                                        "COLOR-BLUE",
                                        null,
                                        List.of(new SkuBatchCreateRequest.Selection(
                                                option.id(),
                                                blue.values().getLast().id()))))),
                fixture.ownerId());

        assertThat(batch.content()).extracting("code").containsExactly("COLOR-RED", "COLOR-BLUE");
        assertThat(batch.content()).extracting("combinationKey").doesNotHaveDuplicates();
        assertThat(batch.version()).isEqualTo(2L);
        assertThat(skuService.findCombinations(
                        fixture.shopId(),
                        product.id(),
                        new com.ecommerce.api.product.dto.SkuCombinationLookupRequest(
                                List.of(batch.content().getFirst().combinationKey())),
                        fixture.ownerId()))
                .extracting("code")
                .containsExactly("COLOR-RED");
    }

    @Test
    void concurrentBatchesWithOneProductVersionHaveOneWinnerAndNoPartialHistory() throws Exception {
        Fixture fixture = fixture();
        var product = products.create(
                fixture.shopId(),
                new ProductCreateRequest("Concurrent SKU", "concurrent-sku", null, fixture.categoryId(), null),
                fixture.ownerId());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var request =
                new SkuBatchCreateRequest(0L, List.of(new SkuBatchCreateRequest.Item("SKU-RACE", null, List.of())));

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> createSkuBatch(fixture, product.id(), request, ready, start));
            var second = pool.submit(() -> createSkuBatch(fixture, product.id(), request, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Object> outcomes = List.of(outcome(first), outcome(second));
            assertThat(outcomes.stream().filter(com.ecommerce.api.product.dto.SkuBatchResult.class::isInstance))
                    .hasSize(1);
            assertThat(outcomes.stream().filter(BusinessException.class::isInstance))
                    .singleElement()
                    .extracting(error -> ((BusinessException) error).code())
                    .isEqualTo(ProductError.PRODUCT_VERSION_CONFLICT.code());
        } finally {
            start.countDown();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM skus WHERE product_id = ?", Integer.class, product.id()))
                .isEqualTo(1);
        assertThat(products.get(fixture.shopId(), product.id(), fixture.ownerId())
                        .version())
                .isEqualTo(1L);
    }

    private Object createSkuBatch(
            Fixture fixture,
            UUID productId,
            SkuBatchCreateRequest request,
            CountDownLatch ready,
            CountDownLatch start) {
        ready.countDown();
        await(start);
        try {
            return skuService.createBatch(fixture.shopId(), productId, request, fixture.ownerId());
        } catch (BusinessException exception) {
            return exception;
        }
    }

    private static VariantOptionCreateRequest option(String name, Status status) {
        VariantOptionCreateRequest request = new VariantOptionCreateRequest();
        request.setName(name);
        request.setStatus(status);
        return request;
    }

    private static com.ecommerce.api.variantoption.application.model.VariantOptionValueCreateRequest value(
            String name, long expectedVersion) {
        var request = new com.ecommerce.api.variantoption.application.model.VariantOptionValueCreateRequest();
        request.setName(name);
        request.setExpectedVersion(expectedVersion);
        return request;
    }

    @Test
    void createsListsUpdatesAndRetainsVersionAndAuditForCanonicalNoOp() {
        Fixture fixture = fixture();
        assertThat(products.suggest(fixture.shopId(), new ProductNameQuery("Cà phê"), fixture.ownerId()))
                .isEqualTo("ca-phe");
        var created = products.create(
                fixture.shopId(),
                new ProductCreateRequest(
                        "  Cà phê e\u0302\u0301  ",
                        "ca-phe",
                        "  Description  ",
                        fixture.categoryId(),
                        fixture.brandId()),
                fixture.ownerId());

        assertThat(created.name()).isEqualTo("Cà phê ế");
        assertThat(created.description()).isEqualTo("Description");
        assertThat(created.publicationStatus()).isEqualTo("DRAFT");
        assertThat(created.version()).isZero();

        var exact = products.list(
                fixture.shopId(),
                new ProductListQuery(0, 20, null, "ca-phe", null, null, null, null),
                fixture.ownerId());
        assertThat(exact.getContent()).extracting(item -> item.id()).containsExactly(created.id());
        assertThat(products.list(
                                fixture.shopId(),
                                new ProductListQuery(0, 20, null, "ca", null, null, null, null),
                                fixture.ownerId())
                        .getContent())
                .isEmpty();

        var unchanged = products.update(
                fixture.shopId(),
                created.id(),
                new ProductUpdateRequest(
                        "Cà phê ế",
                        "ca-phe",
                        "Description",
                        fixture.categoryId(),
                        fixture.brandId(),
                        created.version()),
                fixture.ownerId());
        assertThat(unchanged.version()).isEqualTo(created.version());
        assertThat(unchanged.updatedAt()).isEqualTo(created.updatedAt());

        var edited = products.update(
                fixture.shopId(),
                created.id(),
                new ProductUpdateRequest("Cà phê", "saved-slug", null, fixture.categoryId(), null, created.version()),
                fixture.ownerId());
        assertThat(edited.version()).isEqualTo(created.version() + 1);
        assertThat(edited.brand()).isNull();
        assertThat(edited.description()).isNull();
        assertThat(edited.slug()).isEqualTo("saved-slug");
    }

    @Test
    void productReferencesPreventMasterDeletionAndDuplicateSlugIsShopScoped() {
        Fixture fixture = fixture();
        var product = products.create(
                fixture.shopId(),
                new ProductCreateRequest("Assigned", "assigned", null, fixture.categoryId(), fixture.brandId()),
                fixture.ownerId());
        assertThatThrownBy(() -> products.create(
                        fixture.shopId(),
                        new ProductCreateRequest("Duplicate", "assigned", null, fixture.categoryId(), null),
                        fixture.ownerId()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ProductError.PRODUCT_SLUG_CONFLICT.code()));
        assertThatThrownBy(() -> categories.delete(
                        fixture.categoryId(),
                        new com.ecommerce.api.category.application.model.CategoryDeleteRequest(0L, revision()),
                        fixture.ownerId()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(CategoryError.CATEGORY_IN_USE.code()));
        assertThatThrownBy(() -> brands.delete(fixture.brandId(), 0L))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(BrandError.BRAND_IN_USE.code()));
        assertThat(products.get(fixture.shopId(), product.id(), fixture.ownerId())
                        .id())
                .isEqualTo(product.id());

        Fixture secondShop = fixture(fixture.ownerId());
        var sameSlug = products.create(
                secondShop.shopId(),
                new ProductCreateRequest("Same slug other Shop", "assigned", null, secondShop.categoryId(), null),
                secondShop.ownerId());
        assertThat(sameSlug.slug()).isEqualTo("assigned");
        assertThat(products.suggest(secondShop.shopId(), new ProductNameQuery("Assigned"), secondShop.ownerId()))
                .isEqualTo("assigned-1");
        assertThatThrownBy(() -> products.get(secondShop.shopId(), product.id(), fixture.ownerId()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ProductError.PRODUCT_NOT_FOUND.code()));
    }

    @Test
    void concurrentUpdatesWithOneExpectedVersionHaveOneWinner() throws Exception {
        Fixture fixture = fixture();
        var created = products.create(
                fixture.shopId(),
                new ProductCreateRequest("Concurrent", "concurrent", null, fixture.categoryId(), null),
                fixture.ownerId());
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);

        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                ready.countDown();
                await(start);
                return updateName(fixture, created, "Concurrent A");
            });
            var second = pool.submit(() -> {
                ready.countDown();
                await(start);
                return updateName(fixture, created, "Concurrent B");
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Object> outcomes = List.of(outcome(first), outcome(second));
            assertThat(outcomes.stream().filter(com.ecommerce.api.product.dto.ProductView.class::isInstance))
                    .hasSize(1);
            assertThat(outcomes.stream().filter(BusinessException.class::isInstance))
                    .singleElement()
                    .extracting(exception -> ((BusinessException) exception).code())
                    .isEqualTo(ProductError.PRODUCT_VERSION_CONFLICT.code());
        } finally {
            start.countDown();
        }
        assertThat(products.get(fixture.shopId(), created.id(), fixture.ownerId())
                        .version())
                .isEqualTo(created.version() + 1);
    }

    @Test
    void unchangedInactiveReferencesRemainAndClearingInactiveBrandIsAllowed() {
        Fixture fixture = fixture();
        var created = products.create(
                fixture.shopId(),
                new ProductCreateRequest(
                        "Retained refs", "retained-refs", null, fixture.categoryId(), fixture.brandId()),
                fixture.ownerId());
        var category = categories.get(fixture.categoryId());
        categories.update(
                category.id(),
                new CategoryUpdateRequest(
                        category.name(),
                        category.slug(),
                        category.description(),
                        CategoryImageAction.KEEP,
                        null,
                        Status.INACTIVE,
                        Visibility.valueOf(category.visibility()),
                        category.version()),
                fixture.ownerId());
        var brand = brands.get(fixture.brandId());
        brands.update(
                brand.id(),
                new BrandUpdateRequest(
                        brand.name(),
                        brand.slug(),
                        brand.description(),
                        BrandLogoAction.KEEP,
                        null,
                        Status.INACTIVE,
                        Visibility.valueOf(brand.visibility()),
                        brand.version()),
                fixture.ownerId());

        var unavailableCategory = categories.create(
                new CategoryCreateRequest(
                        "Inactive target " + UUID.randomUUID(),
                        null,
                        null,
                        null,
                        null,
                        Status.INACTIVE,
                        Visibility.PRIVATE),
                fixture.ownerId());
        assertThatThrownBy(() -> products.update(
                        fixture.shopId(),
                        created.id(),
                        new ProductUpdateRequest(
                                created.name(),
                                created.slug(),
                                created.description(),
                                unavailableCategory.id(),
                                fixture.brandId(),
                                created.version()),
                        fixture.ownerId()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception ->
                                assertThat(exception.code()).isEqualTo(CategoryError.CATEGORY_NOT_ASSIGNABLE.code()));

        var retained = products.update(
                fixture.shopId(),
                created.id(),
                new ProductUpdateRequest(
                        "Retained refs updated",
                        created.slug(),
                        null,
                        fixture.categoryId(),
                        fixture.brandId(),
                        created.version()),
                fixture.ownerId());
        assertThat(retained.category().assignable()).isFalse();
        assertThat(retained.brand().assignable()).isFalse();

        var cleared = products.update(
                fixture.shopId(),
                created.id(),
                new ProductUpdateRequest(
                        retained.name(), retained.slug(), null, fixture.categoryId(), null, retained.version()),
                fixture.ownerId());
        assertThat(cleared.brand()).isNull();
        assertThat(cleared.category().id()).isEqualTo(fixture.categoryId());
    }

    @Test
    void supplementaryCodePointBoundariesRoundTripWithoutUtf16Truncation() {
        Fixture fixture = fixture();
        String name = "😀".repeat(200);
        String description = "😀".repeat(4000);
        var product = products.create(
                fixture.shopId(),
                new ProductCreateRequest(name, "emoji-boundary", description, fixture.categoryId(), null),
                fixture.ownerId());
        assertThat(product.name().codePointCount(0, product.name().length())).isEqualTo(200);
        assertThat(product.description().codePointCount(0, product.description().length()))
                .isEqualTo(4000);
        assertThat(product.name()).isEqualTo(name);
        assertThat(product.description()).isEqualTo(description);
    }

    @Test
    void suggestionsUseBoundedNumericSuffixesAndReportExhaustion() {
        Fixture fixture = fixture();
        insertSlugCandidates(fixture, "reserve", 9);
        assertThat(products.suggest(fixture.shopId(), new ProductNameQuery("Reserve"), fixture.ownerId()))
                .isEqualTo("reserve-10");

        insertSlugCandidates(fixture, "counter", 99);
        assertThat(products.suggest(fixture.shopId(), new ProductNameQuery("Counter"), fixture.ownerId()))
                .isEqualTo("counter-100");

        insertSlugCandidates(fixture, "exhausted", 100);
        assertThatThrownBy(
                        () -> products.suggest(fixture.shopId(), new ProductNameQuery("Exhausted"), fixture.ownerId()))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        exception -> assertThat(exception.code())
                                .isEqualTo(ProductError.PRODUCT_SLUG_SUGGESTION_UNAVAILABLE.code()));

        String longBase = "a".repeat(200);
        insertSlug(fixture, longBase);
        String longSuggestion =
                products.suggest(fixture.shopId(), new ProductNameQuery("a".repeat(200)), fixture.ownerId());
        assertThat(longSuggestion).hasSize(200).endsWith("-1");
    }

    @Test
    void simultaneousSameShopSlugClaimsHaveOneWinner() throws Exception {
        Fixture fixture = fixture();
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                ready.countDown();
                await(start);
                return createClaim(fixture, "First claimant");
            });
            var second = pool.submit(() -> {
                ready.countDown();
                await(start);
                return createClaim(fixture, "Second claimant");
            });
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<Object> outcomes = List.of(outcome(first), outcome(second));
            assertThat(outcomes.stream().filter(com.ecommerce.api.product.dto.ProductView.class::isInstance))
                    .hasSize(1);
            assertThat(outcomes.stream().filter(BusinessException.class::isInstance))
                    .singleElement()
                    .extracting(exception -> ((BusinessException) exception).code())
                    .isEqualTo(ProductError.PRODUCT_SLUG_CONFLICT.code());
        } finally {
            start.countDown();
        }
    }

    @Test
    void noOpUpdateConflictsWhenAnotherUpdateCommitsBeforeRootLock() throws Exception {
        Fixture fixture = fixture();
        var created = products.create(
                fixture.shopId(),
                new ProductCreateRequest("No-op race", "no-op-race", "same", fixture.categoryId(), null),
                fixture.ownerId());
        var verificationReached = new CountDownLatch(1);
        var releaseVerification = new CountDownLatch(1);
        doAnswer(invocation -> {
                    verificationReached.countDown();
                    await(releaseVerification);
                    return invocation.callRealMethod();
                })
                .doCallRealMethod()
                .when(productRepository)
                .lockScoped(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        try (var pool = Executors.newFixedThreadPool(1)) {
            var noOp = pool.submit(() -> {
                try {
                    return products.update(
                            fixture.shopId(),
                            created.id(),
                            new ProductUpdateRequest(
                                    created.name(),
                                    created.slug(),
                                    created.description(),
                                    created.category().id(),
                                    null,
                                    created.version()),
                            fixture.ownerId());
                } catch (RuntimeException exception) {
                    return exception;
                }
            });
            assertThat(verificationReached.await(5, TimeUnit.SECONDS)).isTrue();
            var updated = products.update(
                    fixture.shopId(),
                    created.id(),
                    new ProductUpdateRequest(
                            "Changed while no-op waited",
                            created.slug(),
                            created.description(),
                            created.category().id(),
                            null,
                            created.version()),
                    fixture.ownerId());
            assertThat(updated.version()).isEqualTo(created.version() + 1);
            releaseVerification.countDown();
            Object outcome = noOp.get(10, TimeUnit.SECONDS);
            assertThat(outcome)
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            exception -> assertThat(exception.code())
                                    .isEqualTo(ProductError.PRODUCT_VERSION_CONFLICT.code()));
        } finally {
            releaseVerification.countDown();
        }

        var current = products.get(fixture.shopId(), created.id(), fixture.ownerId());
        assertThat(current.name()).isEqualTo("Changed while no-op waited");
        assertThat(current.version()).isEqualTo(created.version() + 1);
        assertThat(current.updatedBy()).isEqualTo(fixture.ownerId());
    }

    private Fixture fixture() {
        return fixture(UUID.randomUUID());
    }

    private Fixture fixture(UUID ownerId) {
        UUID shopId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update(
                "INSERT INTO shops (id, owner_id, name, slug, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                shopId,
                ownerId,
                "Product Shop",
                "product-" + shopId,
                java.sql.Timestamp.from(now),
                ownerId,
                java.sql.Timestamp.from(now),
                ownerId);
        var category = categories.create(
                new CategoryCreateRequest(
                        "Category " + shopId, null, null, null, null, Status.ACTIVE, Visibility.PRIVATE),
                ownerId);
        var brand = brands.create(
                new BrandCreateRequest("Brand " + shopId, null, null, null, Status.ACTIVE, Visibility.PRIVATE),
                ownerId);
        return new Fixture(ownerId, shopId, category.id(), brand.id());
    }

    private long revision() {
        return jdbc.queryForObject("SELECT revision FROM category_structure_state WHERE singleton_id = 1", Long.class);
    }

    private Object updateName(Fixture fixture, com.ecommerce.api.product.dto.ProductView current, String name) {
        try {
            return products.update(
                    fixture.shopId(),
                    current.id(),
                    new ProductUpdateRequest(
                            name,
                            current.slug(),
                            current.description(),
                            current.category().id(),
                            current.brand() == null ? null : current.brand().id(),
                            current.version()),
                    fixture.ownerId());
        } catch (BusinessException exception) {
            return exception;
        }
    }

    private Object createClaim(Fixture fixture, String name) {
        try {
            return products.create(
                    fixture.shopId(),
                    new ProductCreateRequest(name, "same-claim", null, fixture.categoryId(), null),
                    fixture.ownerId());
        } catch (BusinessException exception) {
            return exception;
        }
    }

    private void insertSlugCandidates(Fixture fixture, String base, int lastSuffix) {
        insertSlug(fixture, base);
        for (int suffix = 1; suffix <= lastSuffix; suffix++) insertSlug(fixture, base + "-" + suffix);
    }

    private void insertSlug(Fixture fixture, String slug) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update(
                "INSERT INTO products (id, shop_id, category_id, name, slug, publication_status, version, created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, ?, ?, 'DRAFT', 0, ?, ?, ?, ?)",
                id,
                fixture.shopId(),
                fixture.categoryId(),
                "Reservation " + UUID.randomUUID(),
                slug,
                java.sql.Timestamp.from(now),
                fixture.ownerId(),
                java.sql.Timestamp.from(now),
                fixture.ownerId());
    }

    private static Object outcome(java.util.concurrent.Future<Object> future) throws Exception {
        return future.get(10, TimeUnit.SECONDS);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for test start.");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for test start.", exception);
        }
    }

    private record Fixture(UUID ownerId, UUID shopId, UUID categoryId, UUID brandId) {}
}
