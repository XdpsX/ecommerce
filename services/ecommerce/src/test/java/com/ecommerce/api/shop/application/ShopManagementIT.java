package com.ecommerce.api.shop.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;

import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.model.Visibility;
import com.ecommerce.api.shop.application.model.ShopActivateRequest;
import com.ecommerce.api.shop.application.model.ShopCreateRequest;
import com.ecommerce.api.shop.application.model.ShopUpdateRequest;
import com.ecommerce.api.shop.application.port.OwnerEligibilityVerifier;
import com.ecommerce.api.shop.application.service.ShopService;

@SpringBootTest
@Testcontainers
class ShopManagementIT {
    @Container
    private static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ShopService service;

    @MockitoBean
    OwnerEligibilityVerifier ownerVerifier;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @AfterEach
    void clearShops() {
        jdbc.update("DELETE FROM shops");
    }

    @Test
    void rechecksVersionAfterDelegatedOwnerEligibilityCall() {
        UUID owner = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        var shop = service.create(new ShopCreateRequest(owner, "Test Shop", "test-shop", null, null), actor, "token");
        assertThat(shop.currency()).isEqualTo("VND");
        assertThat(shop.status()).isEqualTo("PENDING");
        assertThat(shop.visibility()).isEqualTo("PRIVATE");
        assertThat(shop.ownerId()).isEqualTo(owner);
        assertThat(shop.createdBy()).isEqualTo(actor);
        assertThat(service.ownedDetail(shop.id(), owner)).isEqualTo(shop);
        assertThatThrownBy(() -> service.ownedDetail(shop.id(), UUID.randomUUID()))
                .isInstanceOf(BusinessException.class);

        var updated = service.update(
                shop.id(), new ShopUpdateRequest("Renamed Shop", "renamed-shop", null, Visibility.PUBLIC, 0L), actor);
        assertThat(updated.version()).isEqualTo(1L);
        assertThat(updated.ownerId()).isEqualTo(owner);
        assertThat(updated.currency()).isEqualTo("VND");
        assertThat(updated.createdBy()).isEqualTo(actor);
        assertThat(updated.updatedBy()).isEqualTo(actor);
        assertThat(service.update(
                                shop.id(),
                                new ShopUpdateRequest("Renamed Shop", "renamed-shop", null, Visibility.PUBLIC, 1L),
                                actor)
                        .version())
                .isEqualTo(1L);

        doAnswer(invocation -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    assertThat((UUID) invocation.getArgument(0)).isEqualTo(owner);
                    assertThat((String) invocation.getArgument(1)).isEqualTo("delegated-token");
                    jdbc.update("UPDATE shops SET version = version + 1 WHERE id = ?", shop.id());
                    return null;
                })
                .when(ownerVerifier)
                .verify(eq(owner), eq("delegated-token"));

        assertThatThrownBy(() -> service.activate(shop.id(), new ShopActivateRequest(1L), actor, "delegated-token"))
                .isInstanceOf(BusinessException.class)
                .satisfies(
                        error -> assertThat(((BusinessException) error).code()).isEqualTo("SHOP_VERSION_CONFLICT"));
        assertThat(service.detail(shop.id()).status()).isEqualTo("PENDING");
        assertThat(service.detail(shop.id()).version()).isEqualTo(2L);
    }
}
