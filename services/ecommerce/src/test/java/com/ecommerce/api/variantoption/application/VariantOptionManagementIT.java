package com.ecommerce.api.variantoption.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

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

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.variantoption.application.model.VariantOptionCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueReorderRequest;
import com.ecommerce.api.variantoption.application.service.VariantOptionService;

@SpringBootTest
@Testcontainers
class VariantOptionManagementIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    VariantOptionService service;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void clearOptions() {
        jdbc.update("DELETE FROM variant_option_values");
        jdbc.update("DELETE FROM variant_options");
    }

    @Test
    void allocatesValuePositionsAndRejectsStaleOptionVersions() {
        UUID actor = UUID.randomUUID();
        VariantOptionCreateRequest request = new VariantOptionCreateRequest();
        request.setName("Color");
        var option = service.create(request, actor);

        var first = service.createValue(option.id(), value("Red", 0L), actor);
        var second = service.createValue(option.id(), value("Blue", 1L), actor);
        assertThat(first.values()).extracting("position").containsExactly(0);
        assertThat(second.values()).extracting("position").containsExactly(0, 1);

        var reordered = service.reorder(
                option.id(),
                new VariantOptionValueReorderRequest(
                        List.of(
                                second.values().get(1).id(),
                                first.values().get(0).id()),
                        2L),
                actor);
        assertThat(reordered.values())
                .extracting("id")
                .containsExactly(
                        second.values().get(1).id(), first.values().get(0).id());
        assertThat(reordered.values()).extracting("position").containsExactly(0, 1);

        assertThatThrownBy(() -> service.createValue(option.id(), value("Green", 2L), actor))
                .isInstanceOf(BusinessException.class)
                .satisfies(error ->
                        assertThat(((BusinessException) error).code()).isEqualTo("VARIANT_OPTION_VERSION_CONFLICT"));
        assertThat(service.get(option.id()).version()).isEqualTo(3L);
    }

    private static VariantOptionValueCreateRequest value(String name, long expectedVersion) {
        VariantOptionValueCreateRequest request = new VariantOptionValueCreateRequest();
        request.setName(name);
        request.setExpectedVersion(expectedVersion);
        return request;
    }
}
