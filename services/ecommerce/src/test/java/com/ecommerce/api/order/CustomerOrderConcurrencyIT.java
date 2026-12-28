package com.ecommerce.api.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CustomerOrderConcurrencyIT extends CustomerOrderFixture {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void concurrentCommandsForOneVersionCanOnlyReserveOnce(boolean sameId) throws Exception {
        var other = sameId ? command : UUID.randomUUID();
        var pair = race(() -> submit(customer, request()), () -> submit(customer, checkout(other, 1, line(sku, 2))));
        pair.getFirst().andExpect(status().isCreated());
        if (sameId) {
            ok(pair.getLast());
        } else {
            error(pair.getLast(), 409, "CHECKOUT_ALREADY_PLACED");
        }
        pair.getLast().andExpect(jsonPath("$.orderId").value(command.toString()));
        assertOnePlacement();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cartEditOrImportWaitingBehindCheckoutMustRecheckVersion(boolean importing) throws Exception {
        String cart = orders.replace("/orders", "/cart");
        var edit = importing ? post(cart + "/imports") : put(cart);
        var body = """
            {"expectedVersion":1,%s"lines":[{"skuId":"%s","productId":"%s","quantity":3}]}
            """.formatted(importing ? "\"importId\":\"" + UUID.randomUUID() + "\"," : "", sku, product);
        var pair = race(
                () -> submit(customer, request()),
                () -> asCustomer(
                        edit.header("X-Storefront-Subject", customer)
                                .contentType("application/json")
                                .content(body),
                        customer,
                        "cart:write"));
        pair.getFirst().andExpect(status().isCreated());
        error(pair.getLast(), 409, "CART_VERSION_CONFLICT");
        assertOnePlacement();
        var newer = carts.replace(customer, shop, cart(2, sku, 3));
        ok(submit(customer, request()));
        assertThat(carts.get(customer, shop)).isEqualTo(newer);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ownerAndCustomerReservationsCannotSpendTheSameStock(boolean backoffice) throws Exception {
        var other = UUID.randomUUID();
        carts.replace(other, shop, cart(0, sku, 4));
        UUID id = UUID.randomUUID();
        var pair = race(
                () -> submit(customer, request()),
                () -> backoffice ? write("", place(id, line(sku, 4))) : submit(other, checkout(id, 1, line(sku, 4))));
        pair.getFirst().andExpect(status().isCreated());
        error(pair.getLast(), 409, "ORDER_INSUFFICIENT_STOCK");
        assertOnePlacement();
        assertThat(carts.get(other, shop).version()).isOne();
    }

    @Test
    void competingAdjustmentSeesReservationVersion() throws Exception {
        var pair = race(
                () -> submit(customer, request()),
                () -> send("/api/shops/" + shop + "/inventory/" + sku + "/adjustments", "stock", """
            {"adjustmentId":"%s","reason":"CORRECTION","delta":-5,"expectedVersion":1}
            """.formatted(
                                UUID.randomUUID())));
        pair.getFirst().andExpect(status().isCreated());
        error(pair.getLast(), 409, "INVENTORY_VERSION_CONFLICT");
        assertOnePlacement();
    }

    private void assertOnePlacement() {
        assertThat(reserved()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_commands", Integer.class))
                .isOne();
        var cart = carts.get(customer, shop);
        assertThat(cart.lines()).isEmpty();
        assertThat(cart.version()).isEqualTo(2);
    }
}
