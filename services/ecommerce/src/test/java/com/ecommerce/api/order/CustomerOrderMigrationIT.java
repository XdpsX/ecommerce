package com.ecommerce.api.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.test.context.TestPropertySource;

import com.ecommerce.api.inventory.OrderFixture;

@TestPropertySource(properties = "spring.flyway.target=14")
class CustomerOrderMigrationIT extends OrderFixture {
    @Test
    void preservesHistoryAndEnforcesImmutableCheckoutBindings() throws Exception {
        UUID order = shipped(line(sku, 1));
        ok(send(cases(), "as", open(UUID.randomUUID(), order, true)));
        ok(write("", place(command, line(sku, 1))));
        var before = shopHistory();
        Flyway.configure().dataSource(jdbc.getDataSource()).load().migrate();
        assertThat(shopHistory()).isEqualTo(before);
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM orders WHERE source='BACKOFFICE_API'
                    AND customer_subject IS NULL AND checkout_cart_version IS NULL
                """, Integer.class)).isEqualTo(2);

        assertThatThrownBy(() -> insert("BACKOFFICE_API", owner, 1L))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert("STOREFRONT_CART", null, 1L))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert("STOREFRONT_CART", owner, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> insert("STOREFRONT_CART", owner, -1L))
                .isInstanceOf(DataIntegrityViolationException.class);
        insert("STOREFRONT_CART", owner, 1L);
        assertThatThrownBy(() -> insert("STOREFRONT_CART", owner, 1L)).isInstanceOf(DuplicateKeyException.class);
        insert("STOREFRONT_CART", UUID.randomUUID(), 1L);
        assertThatThrownBy(() -> jdbc.update(
                        "UPDATE orders SET customer_subject=gen_random_uuid() WHERE customer_subject=?", owner))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(
                        () -> jdbc.update("UPDATE orders SET checkout_cart_version=2 WHERE customer_subject=?", owner))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insert(String source, UUID customer, Long version) {
        jdbc.update("""
                INSERT INTO orders(shop_id,id,source,customer_subject,checkout_cart_version,currency,
                    recipient_name,phone,address,total,priced_at,created_at,created_by,updated_at,updated_by)
                SELECT shop_id,gen_random_uuid(),?,?,?,currency,recipient_name,phone,address,total,
                    priced_at,created_at,created_by,updated_at,updated_by FROM orders WHERE id=?
                """, source, customer, version, command);
    }
}
