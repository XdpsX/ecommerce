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
                            .startsWith("shared/error/");
                    assertThat(source)
                            .as(relative)
                            .doesNotContain(
                                    "org.springframework.jdbc",
                                    "jakarta.persistence",
                                    ".adapter.",
                                    ".config.",
                                    ".domain.",
                                    ".application.service.",
                                    ".application.port.",
                                    ".application.model.");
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
                            .doesNotContain(".adapter.", "jakarta.persistence", "org.springframework.jdbc");
                }
                if (relative.startsWith("brand/domain/") || relative.startsWith("brand/application/")) {
                    assertThat(source)
                            .as("Brand domain/application dependency boundary: %s", relative)
                            .doesNotContain(
                                    ".adapter.", "jakarta.persistence", "org.springframework.jdbc", ".category.");
                }
                if (relative.startsWith("variantoption/domain/") || relative.startsWith("variantoption/application/")) {
                    assertThat(source)
                            .as("Variant Option domain/application dependency boundary: %s", relative)
                            .doesNotContain(
                                    ".adapter.",
                                    "jakarta.persistence",
                                    "org.springframework.jdbc",
                                    ".brand.",
                                    ".category.");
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
