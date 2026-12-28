package com.ecommerce.api.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

import com.ecommerce.api.brand.adapter.http.BrandMediaClient;
import com.ecommerce.api.brand.adapter.persistence.BrandJpaRepository;
import com.ecommerce.api.brand.adapter.persistence.BrandQueryRepository;
import com.ecommerce.api.brand.application.model.BrandCreateRequest;
import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.service.BrandService;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;

class EcommerceOpenApiContractTest {
    @Test
    void storefrontSeparatesAnonymousDiscoveryFromBearerAndSessionCarts() {
        var file = Path.of("../../contracts/openapi/storefront.yaml")
                .toAbsolutePath()
                .normalize();
        var result = new OpenAPIV3Parser().readLocation(file.toString(), null, new ParseOptions());
        assertThat(result.getMessages()).isEmpty();
        var api = result.getOpenAPI();
        assertThat(api.getServers()).extracting("url").containsExactlyInAnyOrder("/api/public", "/api/storefront");
        assertThat(api.getSecurity()).isNullOrEmpty();
        for (var key : List.of("/products", "/shops", "/shops/{shopId}/products/{productId}")) {
            var path = api.getPaths().get(key);
            assertThat(path.readOperations()).containsExactly(path.getGet());
            assertThat(path.getGet().getSecurity()).isNullOrEmpty();
        }
        assertThat(api.getPaths().get("/shops/{shopId}/cart/quote").getPost().getSecurity())
                .isNullOrEmpty();
        String cart = "/shops/{shopId}/cart";
        String orders = "/shops/{shopId}/orders";
        String order = orders + "/{orderId}";
        for (var base : Map.of("/customer", "AccessToken", "/storefront/customer", "Session")
                .entrySet()) {
            var placement = api.getPaths().get(base.getKey() + orders).getPost();
            assertThat(placement.getResponses()).containsKeys("200", "201", "409");
            assertThat(placement
                            .getRequestBody()
                            .getContent()
                            .get("application/json")
                            .getSchema()
                            .get$ref())
                    .isEqualTo("#/components/schemas/CustomerPlacement");
            for (String suffix : List.of(
                    "/carts",
                    cart,
                    cart + "/imports",
                    cart + "/imports/{importId}",
                    "/orders",
                    orders,
                    order,
                    order + "/placement")) {
                var path = api.getPaths().get(base.getKey() + suffix);
                assertThat(path.getServers()).extracting("url").containsExactly("/api");
                for (var op : path.readOperations()) {
                    assertThat(op.getSecurity())
                            .singleElement()
                            .satisfies(rule -> assertThat(rule).containsOnlyKeys(base.getValue()));
                    if (op.getRequestBody() != null) {
                        assertThat(op.getResponses()).containsKey("409");
                        assertThat(op.getParameters()).extracting("$ref").contains("#/components/parameters/Subject");
                    }
                }
            }
        }
    }

    @Test
    void declaresGalleryPublicationAndSkuImageContractsWithoutMediaPermissionsOnReads() {
        Path contract = Path.of("../../contracts/openapi/ecommerce.yaml")
                .toAbsolutePath()
                .normalize();
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);
        OpenAPI api = new OpenAPIV3Parser().read(contract.toUri().toString(), null, options);
        var schemas = api.getComponents().getSchemas();
        assertEquals(
                List.of("DRAFT", "PUBLISHED", "ARCHIVED"),
                schemas.get("ProductPublicationStatus").getEnum());
        Schema<?> gallery = schemas.get("ProductGalleryRequest");
        assertThat(gallery.getRequired())
                .containsExactlyInAnyOrder("expectedVersion", "entries", "clearSkuImageEntryIds");
        assertEquals(
                10,
                ((Schema<?>) schemas.get("ProductGalleryRequest")
                                .getProperties()
                                .get("entries"))
                        .getMaxItems());
        assertThat(schemas.get("ProductSummary").getProperties()).containsKeys("coverImage", "effectivelyVisible");
        assertThat(schemas.get("SkuView").getProperties()).containsKeys("imageGalleryEntryId", "image");
        assertThat(api.getPaths().keySet())
                .contains(
                        "/shops/{shopId}/products/{productId}/gallery",
                        "/shops/{shopId}/products/{productId}/publication",
                        "/shops/{shopId}/products/{productId}/skus/{skuId}/image");
        OpenAPI bff = new OpenAPIV3Parser()
                .read(
                        Path.of("../../contracts/openapi/backoffice-bff.yaml")
                                .toAbsolutePath()
                                .normalize()
                                .toUri()
                                .toString(),
                        null,
                        options);
        for (String suffix : List.of("gallery", "publication", "skus/{skuId}/image")) {
            var operation = bff.getPaths()
                    .get("/api/ecommerce/shops/{shopId}/products/{productId}/" + suffix)
                    .getPut();
            assertThat(operation.getExtensions()).containsEntry("x-csrf-protected", true);
        }
    }

    @Test
    void shopOperationsResolveToRuntimeUrls() {
        Path contract = Path.of("../../contracts/openapi/ecommerce.yaml")
                .toAbsolutePath()
                .normalize();
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        OpenAPI api = new OpenAPIV3Parser().read(contract.toUri().toString(), null, options);

        assertThat(api).isNotNull();
        Map<String, String> expected = Map.of(
                "/admin/shops", "/api/admin/shops",
                "/admin/shops/{id}", "/api/admin/shops/{id}",
                "/admin/shops/{id}/activate", "/api/admin/shops/{id}/activate",
                "/shops", "/api/shops",
                "/shops/{id}", "/api/shops/{id}",
                "/shops/{id}/access", "/api/shops/{id}/access");

        expected.forEach((path, resolved) -> assertThat(
                        api.getPaths().get(path).getServers().getFirst().getUrl() + path)
                .isEqualTo(resolved));
        assertThat(api.getPaths().get("/admin/shops").getGet()).isNotNull();
        assertThat(api.getPaths().get("/admin/shops").getPost()).isNotNull();
        assertThat(api.getPaths().get("/admin/shops/{id}").getGet()).isNotNull();
        assertThat(api.getPaths().get("/admin/shops/{id}").getPut()).isNotNull();
        assertThat(api.getPaths().get("/admin/shops/{id}/activate").getPost()).isNotNull();
        assertThat(api.getPaths().get("/shops").getGet()).isNotNull();
        assertThat(api.getPaths().get("/shops/{id}").getGet()).isNotNull();
        assertThat(api.getPaths().get("/shops/{id}/access").getGet()).isNotNull();
    }

    @Test
    void declaresShopScopedProductAndAssignmentLookupContracts() {
        Path ecommerceContract = Path.of("../../contracts/openapi/ecommerce.yaml")
                .toAbsolutePath()
                .normalize();
        Path bffContract = Path.of("../../contracts/openapi/backoffice-bff.yaml")
                .toAbsolutePath()
                .normalize();
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);
        OpenAPI ecommerce = new OpenAPIV3Parser().read(ecommerceContract.toUri().toString(), null, options);
        OpenAPI bff = new OpenAPIV3Parser().read(bffContract.toUri().toString(), null, options);

        assertThat(ecommerce).isNotNull();
        assertThat(bff).isNotNull();
        assertThat(ecommerce.getPaths().keySet())
                .contains(
                        "/shops/{shopId}/products",
                        "/shops/{shopId}/products/slug-suggestion",
                        "/shops/{shopId}/products/{productId}",
                        "/shops/{shopId}/catalog/categories",
                        "/shops/{shopId}/catalog/brands");
        assertThat(ecommerce.getPaths().get("/shops/{shopId}/products").getGet().getOperationId())
                .isEqualTo("listProducts");
        assertThat(ecommerce
                        .getPaths()
                        .get("/shops/{shopId}/products")
                        .getPost()
                        .getOperationId())
                .isEqualTo("createProduct");
        assertThat(ecommerce
                        .getPaths()
                        .get("/shops/{shopId}/products/{productId}")
                        .getPut()
                        .getOperationId())
                .isEqualTo("updateProduct");
        assertThat(ecommerce
                        .getPaths()
                        .get("/shops/{shopId}/catalog/categories")
                        .getGet()
                        .getOperationId())
                .isEqualTo("listAssignableCategories");
        assertThat(ecommerce
                        .getPaths()
                        .get("/shops/{shopId}/catalog/brands")
                        .getGet()
                        .getOperationId())
                .isEqualTo("listAssignableBrands");
        assertThat(ecommerce
                        .getPaths()
                        .get("/shops/{shopId}/products")
                        .getPost()
                        .getResponses()
                        .get("201"))
                .isNotNull();
        assertThat(ecommerce
                        .getComponents()
                        .getSchemas()
                        .get("ProductCreateRequest")
                        .getRequired())
                .containsExactlyInAnyOrder("name", "slug", "categoryId");
        assertThat(ecommerce
                        .getComponents()
                        .getSchemas()
                        .get("ProductUpdateRequest")
                        .getRequired())
                .containsExactlyInAnyOrder("name", "slug", "categoryId", "expectedVersion");
        Schema<?> name = (Schema<?>) ecommerce
                .getComponents()
                .getSchemas()
                .get("ProductCreateRequest")
                .getProperties()
                .get("name");
        assertThat(name.getMinLength()).isEqualTo(1);
        assertThat(name.getMaxLength()).isEqualTo(200);
        assertThat(ecommerce
                        .getComponents()
                        .getSchemas()
                        .get("WorkspaceCapabilities")
                        .getRequired())
                .contains("productRead", "productWrite", "catalogLookupRead");
        assertThat(bff.getPaths().get("/api/ecommerce/shops/{shopId}/products").getPost())
                .isNotNull()
                .satisfies(operation -> assertThat(operation.getExtensions().get("x-csrf-protected"))
                        .isEqualTo(true));
        assertThat(bff.getPaths()
                        .get("/api/ecommerce/shops/{shopId}/products/{productId}")
                        .getPut())
                .isNotNull()
                .satisfies(operation -> assertThat(operation.getExtensions().get("x-csrf-protected"))
                        .isEqualTo(true));
    }

    @Test
    void declaresScopedSkuConfigurationPricingAndLookupContracts() {
        Path ecommerceContract = Path.of("../../contracts/openapi/ecommerce.yaml")
                .toAbsolutePath()
                .normalize();
        Path bffContract = Path.of("../../contracts/openapi/backoffice-bff.yaml")
                .toAbsolutePath()
                .normalize();
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);
        OpenAPI ecommerce = new OpenAPIV3Parser().read(ecommerceContract.toUri().toString(), null, options);
        OpenAPI bff = new OpenAPIV3Parser().read(bffContract.toUri().toString(), null, options);

        assertThat(ecommerce).isNotNull();
        assertThat(bff).isNotNull();

        for (OpenAPI api : List.of(ecommerce, bff)) {
            String root = (api == bff ? "/api/ecommerce" : "") + "/shops/{shopId}/inventory";
            assertThat(api.getPaths().get(root).getGet().getOperationId()).isEqualTo("listInventory");
            assertThat(api.getPaths().get(root + "/{skuId}").getGet().getOperationId())
                    .isEqualTo("getInventoryItem");
            assertThat(api.getPaths().get(root + "/{skuId}/activity").getGet().getOperationId())
                    .isEqualTo("listInventoryActivity");
            String sales = root.replace("/inventory", "/after-sales");
            assertThat(api.getPaths().get(sales).getGet().getOperationId()).isEqualTo("listAfterSales");
            for (String action : java.util.List.of("cancel", "receive", "refund"))
                assertThat(api.getPaths()
                                .get(sales + "/{caseId}/" + action)
                                .getPost()
                                .getRequestBody()
                                .getRequired())
                        .isTrue();
            String orders = root.replace("/inventory", "/orders");
            assertThat(api.getPaths().get(orders).getGet().getOperationId()).isEqualTo("listOrders");
            assertThat(api.getPaths().get(orders).getPost().getOperationId()).isEqualTo("createOrder");
            assertThat(api.getPaths()
                            .get(orders + "/{orderId}/commands/{commandId}")
                            .getGet()
                            .getOperationId())
                    .isEqualTo("getOrderCommand");
            for (String action : List.of("confirm", "ship", "deliver", "cancel")) {
                var operation =
                        api.getPaths().get(orders + "/{orderId}/" + action).getPost();
                assertThat(operation.getResponses()).containsKeys("200", "400", "403", "404", "409", "503");
                if (api == bff) assertThat(operation.getExtensions()).containsEntry("x-csrf-protected", true);
            }
            var adjustments = api.getPaths().get(root + "/{skuId}/adjustments");
            assertThat(adjustments.getPost().getResponses()).containsKeys("200", "409", "503");
            assertThat(adjustments.getGet().getOperationId()).isEqualTo("listInventoryAdjustments");
            assertThat(api.getPaths()
                            .get(root + "/adjustments/{adjustmentId}")
                            .getGet()
                            .getOperationId())
                    .isEqualTo("getInventoryAdjustment");
        }
        assertThat(ecommerce.getPaths().keySet())
                .contains(
                        "/shops/{shopId}/products/{productId}/options",
                        "/shops/{shopId}/products/{productId}/skus",
                        "/shops/{shopId}/products/{productId}/skus/batch",
                        "/shops/{shopId}/products/{productId}/skus/combinations/lookup",
                        "/shops/{shopId}/products/{productId}/skus/{skuId}",
                        "/shops/{shopId}/products/{productId}/skus/{skuId}/price",
                        "/shops/{shopId}/skus/by-code",
                        "/shops/{shopId}/catalog/variant-options",
                        "/shops/{shopId}/catalog/variant-options/{optionId}/values");
        assertThat(ecommerce.getComponents().getSchemas().get("SkuPriceRequest").getRequired())
                .containsExactlyInAnyOrder("expectedVersion", "basePrice", "salePrice", "saleStartsAt", "saleEndsAt");
        assertThat(ecommerce
                        .getComponents()
                        .getSchemas()
                        .get("SkuCombinationLookupRequest")
                        .getProperties())
                .containsKey("combinationKeys");
        Schema<?> amount = (Schema<?>) ecommerce.getComponents().getSchemas().get("PriceAmount");
        assertThat(amount.getPattern()).isEqualTo("^(0|[1-9][0-9]{0,11})$");
        assertThat(bff.getPaths()
                        .get("/api/ecommerce/shops/{shopId}/products/{productId}/skus/batch")
                        .getPost()
                        .getExtensions())
                .containsEntry("x-csrf-protected", true);
        assertThat(bff.getPaths()
                        .get("/api/ecommerce/shops/{shopId}/products/{productId}/skus/{skuId}/price")
                        .getPut()
                        .getExtensions())
                .containsEntry("x-csrf-protected", true);
    }

    @Test
    void declaresVariantOptionAggregateOperationsOptionalCreateCodesAndBrowserReuse() {
        Path contract = Path.of("../../contracts/openapi/ecommerce.yaml")
                .toAbsolutePath()
                .normalize();
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);
        OpenAPI api = new OpenAPIV3Parser().read(contract.toUri().toString(), null, options);

        assertThat(api).isNotNull();
        assertThat(api.getPaths().keySet())
                .contains(
                        "/variant-options",
                        "/variant-options/{optionId}",
                        "/variant-options/{optionId}/values",
                        "/variant-options/{optionId}/values/order",
                        "/variant-options/{optionId}/values/{valueId}");
        var schemas = api.getComponents().getSchemas();
        assertEquals(List.of("name"), schemas.get("CreateVariantOption").getRequired());
        assertThat(schemas.get("CreateVariantOption").getRequired().contains("code"))
                .isFalse();
        assertThat(((Schema<?>) schemas.get("CreateVariantOption")
                                .getProperties()
                                .get("code"))
                        .getNullable())
                .isNotEqualTo(true);
        Schema<?> createCode =
                (Schema<?>) schemas.get("CreateVariantOption").getProperties().get("code");
        assertThat(createCode.getMinLength()).isEqualTo(1);
        assertThat(createCode.getMaxLength()).isEqualTo(64);
        assertThat(createCode.getPattern()).isEqualTo("^[a-z][a-z0-9]*(_[a-z0-9]+)*$");
        var createValueRequired = schemas.get("CreateVariantValue").getRequired();
        assertThat(createValueRequired.size()).isEqualTo(2);
        assertThat(createValueRequired.contains("name")).isTrue();
        assertThat(createValueRequired.contains("expectedVersion")).isTrue();
        var variantOptionRequired = schemas.get("VariantOption").getRequired();
        assertThat(variantOptionRequired.contains("code")).isTrue();
        assertThat(variantOptionRequired.contains("values")).isTrue();
        Schema<?> pageContent =
                (Schema<?>) schemas.get("VariantOptionPage").getProperties().get("content");
        assertThat(pageContent.getItems().getRequired())
                .contains("code", "name")
                .doesNotContain("values");
        assertThat(api.getPaths()
                        .get("/variant-options/{optionId}/values/order")
                        .getPut()
                        .getRequestBody())
                .isNotNull();

        Path bffContract = Path.of("../../contracts/openapi/backoffice-bff.yaml")
                .toAbsolutePath()
                .normalize();
        OpenAPI bff = new OpenAPIV3Parser().read(bffContract.toUri().toString(), null, options);
        assertThat(bff).isNotNull();
        assertThat(bff.getPaths().keySet())
                .contains(
                        "/api/ecommerce/admin/variant-options",
                        "/api/ecommerce/admin/variant-options/{optionId}/values/order");
        assertThat(bff.getPaths()
                        .get("/api/ecommerce/admin/variant-options")
                        .getPost()
                        .getExtensions())
                .containsEntry("x-csrf-protected", true);
    }

    @Test
    void parsesBrandContractLimitsSecurityAndOptimisticMutationRequirements() {
        Path contract = Path.of("../../contracts/openapi/ecommerce.yaml")
                .toAbsolutePath()
                .normalize();
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);
        OpenAPI api = new OpenAPIV3Parser().read(contract.toUri().toString(), null, options);

        assertThat(api).isNotNull();
        assertThat(api.getPaths().keySet()).contains("/brands", "/brands/slug-suggestion", "/brands/{id}");
        var brands = api.getPaths().get("/brands");
        assertThat(brands.getGet().getOperationId()).isEqualTo("listBrands");
        assertThat(brands.getPost().getOperationId()).isEqualTo("createBrand");
        assertThat(brands.getGet().getSecurity()).isNotEmpty();
        assertThat(brands.getPost().getResponses().get("201").getHeaders()).containsKey("Location");

        var schemas = api.getComponents().getSchemas();
        var create = schemas.get("CreateBrand");
        assertThat(create.getRequired().contains("name")).isTrue();
        assertThat(((Schema<?>) create.getProperties().get("name")).getMaxLength())
                .isEqualTo(100);
        assertThat(((Schema<?>) create.getProperties().get("slug")).getMaxLength())
                .isEqualTo(100);
        Schema<?> slugSchema = (Schema<?>) create.getProperties().get("slug");
        assertThat(slugSchema.getAnyOf()).hasSize(2);
        var manualSlugSchema = slugSchema.getAnyOf().get(0);
        assertThat(manualSlugSchema.getPattern()).isEqualTo("^[a-z0-9]+(-[a-z0-9]+)*$");
        var blankSlugSchema = slugSchema.getAnyOf().get(1);
        assertThat(blankSlugSchema.getPattern()).isEqualTo("^\\s{0,100}$");
        assertThat(Pattern.compile(blankSlugSchema.getPattern()).matcher("   ").matches())
                .isTrue();
        BrandJpaRepository captureCreate = mock(BrandJpaRepository.class);
        when(captureCreate.save(any(BrandData.class))).thenAnswer(invocation -> {
            BrandData brand = invocation.getArgument(0);
            return new BrandData(
                    brand.id(),
                    brand.name(),
                    brand.slug(),
                    brand.description(),
                    brand.logoAssetId(),
                    brand.status(),
                    brand.visibility(),
                    0L,
                    brand.createdAt(),
                    brand.createdBy(),
                    brand.updatedAt(),
                    brand.updatedBy());
        });
        BrandService brandService = new BrandService(
                captureCreate,
                mock(BrandQueryRepository.class),
                mock(BrandMediaClient.class),
                new AbstractPlatformTransactionManager() {
                    @Override
                    protected Object doGetTransaction() {
                        return new Object();
                    }

                    @Override
                    protected void doBegin(Object transaction, TransactionDefinition definition) {}

                    @Override
                    protected void doCommit(DefaultTransactionStatus status) {}

                    @Override
                    protected void doRollback(DefaultTransactionStatus status) {}
                },
                mock(com.ecommerce.api.shop.application.service.ShopService.class));
        assertThat(brandService
                        .create(new BrandCreateRequest("Acme", "", null, null, null, null), UUID.randomUUID())
                        .slug())
                .isEqualTo("acme");
        assertThat(brandService
                        .create(new BrandCreateRequest("Acme", "   ", null, null, null, null), UUID.randomUUID())
                        .slug())
                .isEqualTo("acme");
        assertThat(brandService
                        .create(
                                new BrandCreateRequest("Acme", "manual-acme", null, null, null, null),
                                UUID.randomUUID())
                        .slug())
                .isEqualTo("manual-acme");
        var updateBrandRequired = schemas.get("UpdateBrand").getRequired();
        assertThat(updateBrandRequired.contains("name")).isTrue();
        assertThat(updateBrandRequired.contains("slug")).isTrue();
        assertThat(updateBrandRequired.contains("status")).isTrue();
        assertThat(updateBrandRequired.contains("visibility")).isTrue();
        assertThat(updateBrandRequired.contains("expectedVersion")).isTrue();
        var updateSlugSchema =
                (Schema<?>) schemas.get("UpdateBrand").getProperties().get("slug");
        assertThat(updateSlugSchema.getMinLength()).isEqualTo(1);
        assertThat(updateSlugSchema.getPattern()).isEqualTo("^[a-z0-9]+(-[a-z0-9]+)*$");
        assertThat(((Schema<?>) schemas.get("UpdateBrand").getProperties().get("expectedVersion")).getMinimum())
                .isEqualTo(java.math.BigDecimal.ZERO);
        assertThat(schemas.get("Brand").getProperties().containsKey("effectivelyVisible"))
                .isTrue();
        assertThat(schemas.get("BrandPage").getProperties().containsKey("totalElements"))
                .isTrue();
        assertThat(api.getPaths().get("/brands/{id}").getPut().getDescription())
                .contains("unchanged requests", "optimistic version");
        assertThat(api.getPaths().get("/brands/slug-suggestion").getGet().getDescription())
                .contains("-100", "never reserved");
    }

    @Test
    void parsesCategoryContractAndDeclaresStructuralResponsesAndEffectiveVisibility() {
        Path contract = Path.of("../../contracts/openapi/ecommerce.yaml")
                .toAbsolutePath()
                .normalize();
        ParseOptions options = new ParseOptions();
        options.setResolve(true);
        options.setResolveFully(true);

        OpenAPI api = new OpenAPIV3Parser().read(contract.toUri().toString(), null, options);

        assertThat(api).isNotNull();
        assertThat(api.getPaths().keySet())
                .contains(
                        "/categories",
                        "/categories/{id}",
                        "/categories/{id}/move",
                        "/categories/sibling-order",
                        "/categories/structure");
        assertThat(api.getPaths().get("/categories/structure").getPut().getRequestBody())
                .isNotNull();
        Object structureProperties = api.getPaths()
                .get("/categories/structure")
                .getPut()
                .getResponses()
                .get("200")
                .getContent()
                .get("application/json")
                .getSchema()
                .getProperties();
        assertThat(structureProperties).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) structureProperties).containsKey("structureRevision"))
                .isTrue();
        assertThat(((Map<?, ?>) structureProperties).containsKey("maxDepth")).isTrue();
        assertThat(((Map<?, ?>) structureProperties).containsKey("categories")).isTrue();
        var move = api.getPaths()
                .get("/categories/{id}/move")
                .getPost()
                .getResponses()
                .get("200");
        var reorder = api.getPaths()
                .get("/categories/sibling-order")
                .getPut()
                .getResponses()
                .get("200");
        for (var response : java.util.List.of(move, reorder)) {
            assertThat(response.getHeaders()).containsKey("Cache-Control");
            Object properties =
                    response.getContent().get("application/json").getSchema().getProperties();
            assertThat(properties).isInstanceOf(Map.class);
            assertThat(((Map<?, ?>) properties).containsKey("structureRevision"))
                    .isTrue();
            assertThat(((Map<?, ?>) properties).containsKey("category")).isTrue();
        }
        Object categoryProperties =
                api.getComponents().getSchemas().get("Category").getProperties();
        assertThat(categoryProperties).isInstanceOf(Map.class);
        assertThat(((Map<?, ?>) categoryProperties).containsKey("effectivelyVisible"))
                .isTrue();
        assertThat(api.getPaths().get("/categories").getGet().getResponses().keySet())
                .contains("400", "401", "403");
    }
}
