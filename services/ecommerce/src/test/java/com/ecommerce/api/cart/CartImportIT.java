package com.ecommerce.api.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

import com.ecommerce.api.shared.error.BusinessException;

class CartImportIT extends CartFixture {
    final UUID id = UUID.randomUUID();

    @Test
    void lostResponseRecoversHistoricalReceiptAfterEdits() {
        carts.replace(customer, shop, input(0, null, 2));
        jdbc.update("UPDATE skus SET base_price=0 WHERE id=?", sku);
        var guest = input(1, id, 3);
        carts.importGuest(customer, shop, guest);
        var receipt = carts.findImport(customer, shop, id);
        assertThat(receipt.resultingVersion()).isEqualTo(2);
        var line = carts.get(customer, shop).lines().getFirst();
        assertThat(line.quantity()).isEqualTo(5);
        assertThat(line.unitPrice()).isEqualTo("0");
        assertThat(line.observedUnitPrice()).isEqualTo("123");
        carts.replace(customer, shop, input(2, null, 1));
        assertThat(carts.importGuest(customer, shop, guest)).isEqualTo(receipt);
        assertThat(carts.get(customer, shop).version()).isEqualTo(3);
        assertThatThrownBy(() -> carts.importGuest(customer, shop, input(1, id, 4)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("CART_IMPORT_REUSED");
        assertThatThrownBy(() -> carts.importGuest(customer, shop, input(3, id, 3)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("CART_IMPORT_REUSED");
        assertThatThrownBy(() -> carts.findImport(UUID.randomUUID(), shop, id)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> carts.findImport(customer, UUID.randomUUID(), id))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM customer_cart_imports WHERE import_id=?", id))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void hiddenGuestRemainsGenericAndForeignGuestRollsBack() {
        jdbc.update("UPDATE products SET publication_status='DRAFT' WHERE id=?", product);
        carts.importGuest(customer, shop, input(0, id, 1));
        var line = carts.get(customer, shop).lines().getFirst();
        assertThat(line.name()).isNull();
        assertThat(line.status()).isEqualTo(CartView.Status.UNAVAILABLE);
        UUID other = shop();
        assertThatThrownBy(() -> carts.importGuest(customer, other, input(0, id, 1)))
                .isInstanceOf(BusinessException.class);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customer_carts WHERE shop_id=?", Integer.class, other))
                .isZero();
    }

    @Test
    void limitsRejectEntireImport() {
        var lines = new LinkedHashMap<UUID, CartInput.Line>();
        for (int i = 0; i < 50; i++) {
            UUID item = stock(shop, "ITEM" + i);
            lines.put(item, new CartInput.Line(product(item), item, 999));
        }
        jdbc.update("UPDATE skus SET base_price=999999999999 WHERE shop_id=?", shop);
        var full = carts.replace(customer, shop, new CartInput(0, null, lines));
        assertThat(full.subtotal()).isEqualTo("49949999999950050");
        var first = lines.values().iterator().next();
        var extra = new CartInput.Line(first.productId(), first.skuId(), 1);
        for (var guest : java.util.List.of(input(1, id, 1), new CartInput(1, id, Map.of(first.skuId(), extra)))) {
            assertThatThrownBy(() -> carts.importGuest(customer, shop, guest))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("CART_MERGE_LIMIT");
            assertThatThrownBy(() -> carts.findImport(customer, shop, id)).isInstanceOf(BusinessException.class);
            assertThat(carts.get(customer, shop).subtotal()).isEqualTo(full.subtotal());
        }
    }

    @Test
    void receiptFailureRollsBackAllCartChanges() {
        carts.replace(customer, shop, input(0, null, 1));
        jdbc.execute("ALTER TABLE customer_cart_imports ADD CONSTRAINT simulate_failure CHECK (false) NOT VALID");
        try {
            assertThatThrownBy(() -> carts.importGuest(customer, shop, input(1, id, 3)))
                    .isInstanceOf(DataAccessException.class);
        } finally {
            jdbc.execute("ALTER TABLE customer_cart_imports DROP CONSTRAINT simulate_failure");
        }
        assertThat(carts.get(customer, shop).version()).isOne();
        assertThat(carts.get(customer, shop).lines().getFirst().quantity()).isOne();
        assertThatThrownBy(() -> carts.findImport(customer, shop, id)).isInstanceOf(BusinessException.class);
    }
}
