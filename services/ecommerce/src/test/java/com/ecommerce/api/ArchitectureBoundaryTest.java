package com.ecommerce.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class ArchitectureBoundaryTest {
    @Test
    void keepsHttpAdaptersAtTheWebBoundaryAndTheApplicationEntryPointFreeOfHttpDetails() throws Exception {
        Path sourceRoot = Path.of("src/main/java/com/ecommerce/api");
        try (var paths = Files.walk(sourceRoot)) {
            for (Path path :
                    paths.filter(file -> file.toString().endsWith(".java")).toList()) {
                String relative = sourceRoot.relativize(path).toString().replace('\\', '/');
                String source = Files.readString(path);
                boolean composition = relative.startsWith("config/");
                if (relative.startsWith("shared/")) {
                    assertThat(relative)
                            .as("shared HTTP placement: %s", relative)
                            .matches("shared/(error|web|security|text|model|media)/.*");
                    assertThat(source).as(relative).doesNotContain("org.springframework.jdbc", "jakarta.persistence");
                    assertThat(source.lines()
                                    .map(String::trim)
                                    .filter(line -> line.matches("import (static )?com\\.ecommerce\\.api\\..*"))
                                    .toList())
                            .allSatisfy(line -> assertThat(line)
                                    .matches(
                                            relative.startsWith("shared/error/")
                                                    ? "import (static )?com\\.ecommerce\\.api\\.(shared\\..*|[^.]+\\.application\\.exception\\..*|product\\.exception\\..*)"
                                                    : "import (static )?com\\.ecommerce\\.api\\.shared\\..*"));
                }
                if (!composition
                        && !relative.startsWith("shared/error/")
                        && (source.contains("org.springframework.web.")
                                || source.contains("org.springframework.http.")
                                || source.contains("org.springframework.security.web.")
                                || source.contains("jakarta.servlet."))) {
                    assertThat(relative).as("HTTP boundary: %s", relative).matches("[^/]+/adapter/web/.*");
                }
                if (relative.startsWith("category/domain/") || relative.startsWith("category/application/")) {
                    assertThat(source)
                            .as("Category domain/application dependency boundary: %s", relative)
                            .doesNotContain("jakarta.persistence", "org.springframework.jdbc");
                    if (source.contains("com.ecommerce.api.category.adapter.")) {
                        assertThat(relative).isEqualTo("category/application/service/CategoryService.java");
                        assertThat(source.lines()
                                        .map(String::trim)
                                        .filter(line -> line.startsWith("import com.ecommerce.api.category.adapter."))
                                        .toList())
                                .allSatisfy(
                                        line -> assertThat(line)
                                                .isIn(
                                                        "import com.ecommerce.api.category.adapter.http.CategoryMediaClient;",
                                                        "import com.ecommerce.api.category.adapter.persistence.CategoryJpaRepository;",
                                                        "import com.ecommerce.api.category.adapter.persistence.CategoryQueryRepository;"));
                    }
                }
                if (relative.startsWith("brand/domain/") || relative.startsWith("brand/application/")) {
                    assertThat(source)
                            .as("Brand domain/application dependency boundary: %s", relative)
                            .doesNotContain(
                                    "jakarta.persistence",
                                    "org.springframework.jdbc",
                                    ".generated.jooq.",
                                    ".category.");
                    if (source.contains("com.ecommerce.api.brand.adapter.")) {
                        assertThat(relative).startsWith("brand/application/service/");
                        assertThat(source.lines()
                                        .map(String::trim)
                                        .filter(line -> line.startsWith("import com.ecommerce.api.brand.adapter."))
                                        .toList())
                                .allSatisfy(
                                        importLine -> assertThat(importLine)
                                                .isIn(
                                                        "import com.ecommerce.api.brand.adapter.http.BrandMediaClient;",
                                                        "import com.ecommerce.api.brand.adapter.persistence.BrandJpaRepository;",
                                                        "import com.ecommerce.api.brand.adapter.persistence.BrandQueryRepository;"));
                    }
                }
                if (relative.startsWith("variantoption/domain/") || relative.startsWith("variantoption/application/")) {
                    assertThat(source)
                            .as("Variant Option domain/application dependency boundary: %s", relative)
                            .doesNotContain("jakarta.persistence", "org.springframework.jdbc", ".brand.", ".category.");
                    if (source.contains("com.ecommerce.api.variantoption.adapter.")) {
                        assertThat(relative).isEqualTo("variantoption/application/service/VariantOptionService.java");
                        assertThat(source.lines()
                                        .map(String::trim)
                                        .filter(line ->
                                                line.startsWith("import com.ecommerce.api.variantoption.adapter."))
                                        .toList())
                                .containsExactly(
                                        "import com.ecommerce.api.variantoption.adapter.persistence.VariantOptionRepository;");
                    }
                }
                if (relative.startsWith("shop/domain/") || relative.startsWith("shop/application/")) {
                    assertThat(source)
                            .as("Shop domain/application dependency boundary: %s", relative)
                            .doesNotContain("jakarta.persistence", "org.springframework.jdbc", ".brand.", ".category.");
                    if (source.contains("com.ecommerce.api.shop.adapter.persistence.")) {
                        assertThat(relative).isEqualTo("shop/application/service/ShopService.java");
                        assertThat(source.lines()
                                        .map(String::trim)
                                        .filter(line ->
                                                line.startsWith("import com.ecommerce.api.shop.adapter.persistence."))
                                        .toList())
                                .containsExactly("import com.ecommerce.api.shop.adapter.persistence.ShopRepository;");
                    }
                }
                String packageSuffix = relative.contains("/")
                        ? "." + relative.substring(0, relative.lastIndexOf('/')).replace('/', '.')
                        : "";
                assertThat(source).as(relative).contains("package com.ecommerce.api" + packageSuffix + ";");
            }
        }
        assertThat(Files.exists(sourceRoot.resolve("config/ResourceServerSecurityConfiguration.java")))
                .isTrue();
        assertThat(Files.exists(sourceRoot.resolve("shared/error/GlobalExceptionHandler.java")))
                .isTrue();
        assertThat(Files.exists(sourceRoot.resolve("shared/error/ApiProblems.java")))
                .isTrue();
    }
}
