package com.ecommerce.api.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import com.ecommerce.api.shared.error.BusinessException;

class CartIT extends CartFixture {
    @Test
    void indexOnlyReturnsNonemptyCartsInStablePages() {
        for (int i = 0; i < 25; i++) {
            UUID id = shop();
            UUID item = stock(id, "TEST");
            var line = new CartInput.Line(product(item), item, 1);
            carts.replace(customer, id, new CartInput(0, null, Map.of(item, line)));
        }
        var first = carts.index(customer, 0);
        assertThat(first.items()).hasSize(24);
        assertThat(first.hasNext()).isTrue();
        var second = carts.index(customer, 1);
        assertThat(second.items()).hasSize(1);
        assertThat(second.hasNext()).isFalse();
        assertThat(java.util.stream.Stream.concat(first.items().stream(), second.items().stream())
                        .map(s -> s.shopId().toString())
                        .toList())
                .isSorted()
                .doesNotHaveDuplicates();
        assertThat(carts.index(UUID.randomUUID(), 0).items()).isEmpty();
    }

    @Test
    void quoteOutageCannotMasqueradeAsEmptySuccess() throws Exception {
        jdbc.execute("ALTER TABLE inventory_balances RENAME TO offline_inventory");
        try {
            quote("").andExpect(status().is5xxServerError());
        } finally {
            jdbc.execute("ALTER TABLE offline_inventory RENAME TO inventory_balances");
        }
    }

    private ResultActions quote(String lines) throws Exception {
        return mvc.perform(post("/api/public/shops/" + shop + "/cart/quote")
                .contentType("application/json")
                .content("{\"lines\":[" + lines + "]}"));
    }

    @Test
    void quoteValidatesReferencesAndQuantitiesAndNeverReserves() throws Exception {
        String line = "{\"skuId\":\"" + sku + "\",\"productId\":\"" + product + "\",\"quantity\":6}";
        quote(line)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value("738"))
                .andExpect(jsonPath("$.lines[0].status").value("INSUFFICIENT_STOCK"))
                .andExpect(jsonPath("$.lines[0].remaining").doesNotExist());
        quote("").andExpect(status().isOk()).andExpect(jsonPath("$.lines").isEmpty());
        quote(line + "," + line).andExpect(status().isBadRequest());
        quote(line.replace(product.toString(), UUID.randomUUID().toString())).andExpect(status().isBadRequest());
        for (String invalid : new String[] {"0", "1000", "1.1", "\"1\""}) {
            quote(line.replace(":6}", ":" + invalid + "}")).andExpect(status().isBadRequest());
        }
        assertThat(jdbc.queryForObject("SELECT version FROM inventory_balances WHERE sku_id=?", Long.class, sku))
                .isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customer_carts WHERE shop_id=?", Integer.class, shop))
                .isZero();
    }

    @Test
    void readsNoOpsAndEditsRespectObservationsAndVersion() {
        assertThat(carts.get(customer, shop).version()).isZero();
        var view = carts.replace(customer, shop, input(0, null, 5));
        assertThat(view.subtotal()).isEqualTo("615");
        assertThat(view.hasIssues()).isFalse();
        assertThat(carts.get(UUID.randomUUID(), shop).lines()).isEmpty();
        assertThat(carts.index(customer, 0).items()).containsExactly(new CartView.Summary(shop, "Shop", 1));
        UUID other = shop();
        assertThat(carts.get(customer, other).lines()).isEmpty();
        assertThatThrownBy(() -> carts.replace(customer, other, input(0, null, 1)))
                .isInstanceOf(BusinessException.class);
        jdbc.update(
                "UPDATE skus SET sale_price=0,sale_starts_at=now(),sale_ends_at=now()+interval '1 day' WHERE id=?",
                sku);
        var noOp = carts.replace(customer, shop, input(1, null, 5));
        assertThat(noOp.version()).isOne();
        assertThat(noOp.subtotal()).isEqualTo("0");
        var changed = carts.get(customer, shop).lines().getFirst();
        assertThat(changed.priceChanged()).isTrue();
        assertThat(changed.observedUnitPrice()).isEqualTo("123");
        assertThatThrownBy(() -> carts.replace(customer, shop, input(0, null, 5)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("CART_VERSION_CONFLICT");
        assertThat(carts.replace(customer, shop, input(1, null, 4))
                        .lines()
                        .getFirst()
                        .observedUnitPrice())
                .isEqualTo("0");
        jdbc.update("UPDATE skus SET sale_starts_at=now()-interval '1 day',sale_ends_at=now() WHERE id=?", sku);
        assertThat(carts.get(customer, shop).subtotal()).isEqualTo("492");
        assertThat(carts.replace(customer, shop, new CartInput(2, null, Map.of()))
                        .version())
                .isEqualTo(3);
        assertThat(carts.index(customer, 0).items()).isEmpty();
    }

    @Test
    void savedIntentSurvivesVisibilityChangesAndUnverifiedStock() {
        carts.replace(customer, shop, input(0, null, 1));
        UUID unverified = com.ecommerce.api.inventory.InventoryMigrationIT.sku(jdbc, shop, owner, "ZERO", "Zero");
        jdbc.update("UPDATE products SET publication_status='PUBLISHED' WHERE id=?", product(unverified));
        jdbc.update("INSERT INTO inventory_balances(sku_id,shop_id) VALUES (?,?)", unverified, shop);
        var zero = new CartInput(0, null, Map.of(unverified, new CartInput.Line(product(unverified), unverified, 1)));
        assertThat(carts.quote(shop, zero).lines().getFirst().status()).isEqualTo(CartView.Status.INSUFFICIENT_STOCK);
        jdbc.update("UPDATE skus SET status='INACTIVE' WHERE id=?", sku);
        assertThat(carts.get(customer, shop).lines().getFirst().name()).isNull();
        jdbc.update("UPDATE skus SET status='ACTIVE' WHERE id=?", sku);
        jdbc.update("UPDATE products SET publication_status='DRAFT' WHERE id=?", product);
        assertThat(carts.get(customer, shop).lines().getFirst().unitPrice()).isNull();
        jdbc.update("UPDATE products SET publication_status='PUBLISHED' WHERE id=?", product);
        jdbc.update("UPDATE shops SET visibility='PRIVATE' WHERE id=?", shop);
        var hidden = carts.replace(customer, shop, input(1, null, 3));
        assertThat(hidden.shopName()).isNull();
        assertThat(hidden.subtotal()).isEqualTo("0");
        assertThat(hidden.lines().getFirst().status()).isEqualTo(CartView.Status.UNAVAILABLE);
        assertThat(hidden.lines().getFirst().observedUnitPrice()).isEqualTo("123");
        assertThatThrownBy(() -> carts.replace(UUID.randomUUID(), shop, input(0, null, 3)))
                .isInstanceOf(BusinessException.class);
    }
}
