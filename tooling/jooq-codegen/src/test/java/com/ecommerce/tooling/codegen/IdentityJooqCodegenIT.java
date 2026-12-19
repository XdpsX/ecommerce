package com.ecommerce.tooling.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.flywaydb.core.Flyway;
import org.jooq.codegen.GenerationTool;
import org.jooq.meta.jaxb.Configuration;
import org.jooq.meta.jaxb.Database;
import org.jooq.meta.jaxb.Generator;
import org.jooq.meta.jaxb.Jdbc;
import org.jooq.meta.jaxb.Target;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers
class IdentityJooqCodegenIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Test
    void generatesSourcesFromIdentityFlywaySchema() throws Exception {
        String repoRootProperty = System.getProperty("jooq.codegen.repoRoot");
        String outputProperty = System.getProperty("jooq.codegen.outputDir");
        assertThat(repoRootProperty)
                .as("-Djooq.codegen.repoRoot must point at the repository root")
                .isNotBlank();
        assertThat(outputProperty)
                .as("-Djooq.codegen.outputDir must point at Identity target output")
                .isNotBlank();
        Path repoRoot = Path.of(repoRootProperty).toAbsolutePath().normalize();
        Path migrations = repoRoot.resolve("services/identity/src/main/resources/db/migration");
        Path output = Path.of(outputProperty).toAbsolutePath().normalize();
        assertThat(output).isEqualTo(repoRoot.resolve("services/identity/target/generated-sources/jooq"));
        assertThat(migrations).isDirectory();

        Flyway.configure()
                .dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
                .locations("filesystem:" + migrations)
                .load()
                .migrate();

        GenerationTool.generate(new Configuration().withJdbc(new Jdbc()
                        .withDriver("org.postgresql.Driver")
                        .withUrl(postgres.getJdbcUrl())
                        .withUser(postgres.getUsername())
                        .withPassword(postgres.getPassword()))
                .withGenerator(new Generator().withDatabase(new Database()
                                .withName("org.jooq.meta.postgres.PostgresDatabase")
                                .withIncludes(".*")
                                .withExcludes("flyway_schema_history")
                                .withInputSchema("public"))
                        .withTarget(new Target()
                                .withPackageName("com.ecommerce.identity.generated.jooq")
                                .withDirectory(output.toString())
                                .withClean(true))));

        try (var javaFiles = Files.walk(output)) {
            assertThat(javaFiles.filter(path -> path.toString().endsWith(".java"))).isNotEmpty();
        }
    }
}
