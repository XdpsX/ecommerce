package com.ecommerce.api.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.ecommerce.api.cart.CartInput;

class CustomerOrderPlacementIT extends CustomerOrderFixture {
    @Test
    void rejectsStalePartialMismatchedAndRepricedCartsWithoutAnyEffects() throws Exception {
        UUID other = stock("TWO", 1);
        var lines =
                Map.of(sku, new CartInput.Line(product, sku, 2), other, new CartInput.Line(product(other), other, 1));
        carts.replace(customer, shop, new CartInput(1, null, lines));
        var before = carts.get(customer, shop);
        var first = line(sku, 2);
        var second = line(other, 1);
        for (var invalid : List.of(
                checkout(command, 1, first, second),
                checkout(command, 2, first),
                checkout(command, 2, line(sku, 1), second))) {
            error(submit(customer, invalid), 409, "CART_VERSION_CONFLICT");
        }
        var request = checkout(command, 2, first, second);
        error(submit(customer, request.replace("\"123\"", "\"456\"")), 409, "ORDER_PRICE_CHANGED");
        assertThat(carts.get(customer, shop)).isEqualTo(before);
        assertNoPlacement();
        submit(customer, request)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value("369"));
        assertThat(reserved()).isEqualTo(3);
        ok(submit(customer, checkout(command, 2, second, first)));
    }

    @Test
    void shortageAndFailedCommitRollBackCartOrderReceiptAndReservation() throws Exception {
        var before = carts.replace(customer, shop, cart(1, sku, 6));
        error(submit(customer, checkout(command, 2, line(sku, 6))), 409, "ORDER_INSUFFICIENT_STOCK");
        assertNoPlacement();
        assertThat(carts.get(customer, shop)).isEqualTo(before);
        var uncounted = stock("EMPTY", 0);
        carts.replace(customer, shop, cart(2, uncounted, 1));
        error(submit(customer, checkout(command, 3, line(uncounted, 1))), 409, "ORDER_OPENING_STOCK_UNVERIFIED");
        assertNoPlacement();

        var ready = carts.replace(customer, shop, cart(3, sku, 2));
        jdbc.execute("""
                CREATE FUNCTION pause_order_commit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'commit failure'; END $$;
                CREATE CONSTRAINT TRIGGER fail_checkout AFTER UPDATE ON customer_carts
                    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION pause_order_commit()
                """);
        String body = checkout(command, 4, line(sku, 2));
        submit(customer, body).andExpect(status().isInternalServerError());
        assertThat(carts.get(customer, shop)).isEqualTo(ready);
        assertNoPlacement();
        fetch(customer, orders + "/" + command + "/placement").andExpect(status().isNotFound());
        jdbc.execute("DROP FUNCTION pause_order_commit() CASCADE");
        submit(customer, body).andExpect(status().isCreated());
    }

    private void assertNoPlacement() {
        for (String table : List.of(
                "orders", "order_lines", "order_commands", "inventory_order_allocations", "inventory_order_events")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class))
                    .as(table)
                    .isZero();
        }
        assertThat(reserved()).isZero();
    }

    @Test
    void enforcesNormalizedCodePointLimitsAndCanonicalVnd() throws Exception {
        String name = "ế".repeat(99) + "😀";
        String body = request()
                .replace("Sample %", name)
                .replace("0123", "1".repeat(32))
                .replace("Test street", "a".repeat(500))
                .replace("\"lines\"", "\"note\":\"" + "b".repeat(500) + "\",\"lines\"");
        var fields = Map.of(
                "recipientName", name, "phone", "1".repeat(32), "address", "a".repeat(500), "note", "b".repeat(500));
        for (var field : fields.entrySet()) {
            String value = field.getValue();
            submit(customer, body.replace(value, value + "x"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].pointer").value("/" + field.getKey()));
        }
        for (String amount : List.of("0123", "-1", "1.0", "1000000000000")) {
            submit(customer, body.replace("\"123\"", "\"" + amount + "\"")).andExpect(status().isBadRequest());
        }
        submit(customer, body.replace("ế", "e\u0302\u0301")).andExpect(status().isCreated());
        ok(submit(customer, body));
        fetch(customer, orders + "/" + command)
                .andExpect(jsonPath("$.recipientName").value(name));
        error(submit(customer, body.replace(name, "Other")), 409, "ORDER_COMMAND_CONFLICT");
        error(submit(customer, checkout(command, 2, line(sku, 2))), 409, "ORDER_COMMAND_CONFLICT");
    }

    @Test
    void acceptsZeroAndLargeExactTotalsAndRejectsExpiredSale() throws Exception {
        jdbc.update("UPDATE skus SET base_price=0 WHERE id=?", sku);
        submit(customer, request().replace("\"123\"", "\"0\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value("0"))
                .andExpect(jsonPath("$.paymentStatus").value("UNCOLLECTED"));
        UUID large = stock("LARGE", 999);
        jdbc.update("""
            UPDATE skus SET base_price=999999999999,sale_price=123,sale_starts_at=now()-interval '2 days',
                sale_ends_at=now()-interval '1 day' WHERE id=?
            """, large);
        carts.replace(customer, shop, cart(2, large, 999));
        String body = checkout(UUID.randomUUID(), 3, line(large, 999));
        error(submit(customer, body), 409, "ORDER_PRICE_CHANGED");
        submit(customer, body.replace("\"123\"", "\"999999999999\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.total").value("998999999999001"));
    }
}
