package com.ecommerce.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandFilter;
import com.ecommerce.api.brand.application.model.BrandPageData;
import com.ecommerce.api.brand.application.port.BrandPersistence;
import com.ecommerce.api.brand.application.service.BrandService;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;

class EcommerceOpenApiContractTest {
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
        assertThat(schemas.get("CreateVariantOption").getRequired()).containsExactly("name");
        assertThat(schemas.get("CreateVariantOption").getRequired()).doesNotContain("code");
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
        assertThat(schemas.get("CreateVariantValue").getRequired())
                .containsExactlyInAnyOrder("name", "expectedVersion");
        assertThat(schemas.get("VariantOption").getRequired()).contains("code", "values");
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
        BrandPersistence captureCreate = new BrandPersistence() {
            @Override
            public BrandPageData findPage(BrandFilter filter, int page, int size) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Optional<BrandData> findById(UUID id) {
                throw new UnsupportedOperationException();
            }

            @Override
            public BrandData save(BrandData brand) {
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
            }

            @Override
            public void delete(BrandData brand) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Set<String> findExistingSlugs(java.util.List<String> slugs) {
                throw new UnsupportedOperationException();
            }
        };
        assertThat(new BrandService(captureCreate)
                        .create(new BrandService.Create("Acme", "", null, null, null, null), UUID.randomUUID())
                        .slug())
                .isEqualTo("acme");
        assertThat(new BrandService(captureCreate)
                        .create(new BrandService.Create("Acme", "   ", null, null, null, null), UUID.randomUUID())
                        .slug())
                .isEqualTo("acme");
        assertThat(new BrandService(captureCreate)
                        .create(
                                new BrandService.Create("Acme", "manual-acme", null, null, null, null),
                                UUID.randomUUID())
                        .slug())
                .isEqualTo("manual-acme");
        assertThat(schemas.get("UpdateBrand")
                        .getRequired()
                        .containsAll(Set.of("name", "slug", "status", "visibility", "expectedVersion")))
                .isTrue();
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
