package com.ecommerce.identity.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.identity.admin.application.exception.DuplicateAdministratorException;

@SpringBootTest(properties = "identity.server-enabled=false")
@Testcontainers
class CustomerIdentityIT {
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18.6");

    @Autowired
    CustomerRegistrationService registration;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Test
    void concurrentNormalizedUsernameGrantsExactlyOneCustomer() throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> attempt("  Cart.Race ", start));
            var b = pool.submit(() -> attempt("cart.race", start));
            assertThat(a.get(20, TimeUnit.SECONDS)).isNotEqualTo(b.get(20, TimeUnit.SECONDS));
        }
        assertThat(jdbc.queryForList("""
                SELECT r.code FROM administrators a
                JOIN administrator_roles ar ON ar.administrator_id=a.id
                JOIN roles r ON r.id=ar.role_id WHERE a.username='cart.race'
                """, String.class)).containsExactly("CUSTOMER");
    }

    private boolean attempt(String username, CyclicBarrier start) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            registration.register(username, null, "cart-test-password");
            return true;
        } catch (DuplicateAdministratorException duplicate) {
            return false;
        }
    }

    @Test
    void missingGrantRollsBackTheCredentialInsert() {
        assertThat(jdbc.update("UPDATE roles SET code='TEST_ABSENT' WHERE code='CUSTOMER'"))
                .isOne();
        try {
            assertThatThrownBy(() -> registration.register("rollback", null, "cart-test-password"))
                    .hasMessageContaining("CUSTOMER role");
            assertThat(jdbc.queryForObject(
                            "SELECT count(*) FROM administrators WHERE username='rollback'", Integer.class))
                    .isZero();
        } finally {
            jdbc.update("UPDATE roles SET code='CUSTOMER' WHERE code='TEST_ABSENT'");
        }
    }
}
