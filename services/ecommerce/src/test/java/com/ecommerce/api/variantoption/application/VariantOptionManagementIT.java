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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.variantoption.application.model.VariantOptionCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionUpdateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueReorderRequest;
import com.ecommerce.api.variantoption.application.model.VariantSelection;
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

    @Autowired
    PlatformTransactionManager transactionManager;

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

    @Test
    void selectionEligibilityRequiresAnOuterTransactionAndChecksTheExactActivePair() {
        UUID actor = UUID.randomUUID();
        var option = service.create(option("Color", Status.ACTIVE), actor);
        var valueRequest = value("Red", 0L);
        valueRequest.setStatus(Status.ACTIVE);
        var value =
                service.createValue(option.id(), valueRequest, actor).values().getFirst();
        var transaction = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> service.lockAssignableOptions(List.of(option.id())))
                .isInstanceOf(IllegalTransactionStateException.class);
        Boolean optionAssignable = transaction.execute(status -> service.lockAssignableOptions(List.of(option.id())));
        Boolean selectionAssignable = transaction.execute(
                status -> service.lockAssignableSelections(List.of(new VariantSelection(option.id(), value.id()))));
        Boolean foreignSelectionAssignable = transaction.execute(status ->
                service.lockAssignableSelections(List.of(new VariantSelection(option.id(), UUID.randomUUID()))));
        assertThat(optionAssignable).isTrue();
        assertThat(selectionAssignable).isTrue();
        assertThat(foreignSelectionAssignable).isFalse();

        service.update(option.id(), new VariantOptionUpdateRequest("Color", Status.INACTIVE, 1L), actor);
        Boolean inactiveSelectionAssignable = transaction.execute(
                status -> service.lockAssignableSelections(List.of(new VariantSelection(option.id(), value.id()))));
        assertThat(inactiveSelectionAssignable).isFalse();
    }

    private static VariantOptionCreateRequest option(String name, Status status) {
        VariantOptionCreateRequest request = new VariantOptionCreateRequest();
        request.setName(name);
        request.setStatus(status);
        return request;
    }

    private static VariantOptionValueCreateRequest value(String name, long expectedVersion) {
        VariantOptionValueCreateRequest request = new VariantOptionValueCreateRequest();
        request.setName(name);
        request.setExpectedVersion(expectedVersion);
        return request;
    }
}
