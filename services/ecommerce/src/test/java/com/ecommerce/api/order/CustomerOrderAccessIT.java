package com.ecommerce.api.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.ecommerce.api.inventory.InventoryMigrationIT;

import tools.jackson.databind.ObjectMapper;

class CustomerOrderAccessIT extends CustomerOrderFixture {
    private static final String SUBJECT = "X-Storefront-Subject";
    private static final String[] SUMMARY = {
        "orderId", "shopId", "placedAt", "total", "currency", "status", "paymentStatus"
    };

    @Autowired
    ObjectMapper json;

    @Test
    void separatesCreateReadAndCartPermissionsAndChecksCapturedSubject() throws Exception {
        mvc.perform(post(orders)).andExpect(status().isUnauthorized());
        asCustomer(
                        post(orders)
                                .header(SUBJECT, customer)
                                .contentType("application/json")
                                .content(request()),
                        customer,
                        READ)
                .andExpect(status().isForbidden());
        asCustomer(get(orders.replace("/orders", "/cart")), customer, CREATE).andExpect(status().isForbidden());
        error(
                asCustomer(
                        post(orders)
                                .header(SUBJECT, owner)
                                .contentType("application/json")
                                .content(request()),
                        customer,
                        CREATE),
                409,
                "CART_SESSION_CHANGED");
        for (String field : List.of("customerSubject", "source", "total", "status", "paymentStatus")) {
            submit(customer, request().replace("\"lines\"", "\"" + field + "\":\"forbidden\",\"lines\""))
                    .andExpect(status().isBadRequest());
        }
        assertThat(carts.get(customer, shop).version()).isOne();
        submit(customer, request()).andExpect(status().isCreated());
        ok(submit(customer, request()));
        for (String path : List.of(INDEX, orders + "/" + command, orders + "/" + command + "/placement")) {
            asCustomer(get(path).header(SUBJECT, customer), customer, CREATE).andExpect(status().isForbidden());
            error(asCustomer(get(path).header(SUBJECT, owner), customer, READ), 409, "CART_SESSION_CHANGED");
            ok(fetch(customer, path));
        }
        asCustomer(post(orders + "/" + command + "/confirm").header(SUBJECT, customer), customer, CREATE)
                .andExpect(status().isForbidden());
    }

    @Test
    void privateReadsAndReplaySurviveFulfillmentAndCatalogHiding() throws Exception {
        String body = request().replace("\"lines\"", "\"note\":\"Ring twice\",\"lines\"");
        String receipt = submit(customer, body)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(json.readTree(receipt).propertyNames()).containsExactlyInAnyOrder(SUMMARY);
        String path = "/" + command;
        ok(write(path + "/confirm", action(0, "")));
        ok(write(path + "/ship", action(1, ",\"handoverConfirmed\":true,\"tracking\":\"private\"")));
        ok(write(path + "/deliver", delivery()));
        assertThat(reserved()).isZero();
        assertThat(jdbc.queryForObject("SELECT on_hand FROM inventory_balances", Integer.class))
                .isEqualTo(3);
        jdbc.update("UPDATE shops SET status='PENDING',visibility='PRIVATE'");
        jdbc.update("UPDATE products SET name='Renamed',publication_status='ARCHIVED'");
        jdbc.update("UPDATE skus SET base_price=500");
        assertThat(ok(submit(customer, body))).isEqualTo(receipt);
        assertThat(ok(fetch(customer, orders + path + "/placement"))).isEqualTo(receipt);
        var detail = json.readTree(ok(fetch(customer, orders + path)));
        assertThat(detail.propertyNames())
                .containsExactlyInAnyOrder(
                        "orderId",
                        "shopId",
                        "placedAt",
                        "total",
                        "currency",
                        "status",
                        "paymentStatus",
                        "recipientName",
                        "phone",
                        "address",
                        "note",
                        "lines");
        assertThat(detail.path("status").asString()).isEqualTo("DELIVERED");
        assertThat(detail.path("paymentStatus").asString()).isEqualTo("COLLECTED");
        assertThat(detail.path("note").asString()).isEqualTo("Ring twice");
        var line = detail.path("lines").get(0);
        assertThat(line.propertyNames())
                .containsExactlyInAnyOrder(
                        "skuId",
                        "productId",
                        "productName",
                        "skuCode",
                        "selections",
                        "unitPrice",
                        "quantity",
                        "lineTotal");
        assertThat(line.path("productName").asString()).isEqualTo("Product ONE");
        assertThat(line.path("unitPrice").asString()).isEqualTo("123");
        assertThat(line.path("lineTotal").asString()).isEqualTo("246");
        var summary = json.readTree(ok(fetch(customer, INDEX))).path("items").get(0);
        assertThat(summary.propertyNames()).containsExactlyInAnyOrder(SUMMARY);
        assertThat(summary.path("status").asString()).isEqualTo("DELIVERED");
    }

    @Test
    void ownerAndForeignCustomerIdsCannotBeAdoptedOrRead() throws Exception {
        UUID legacy = UUID.randomUUID();
        ok(write("", place(legacy, line(sku, 2))));
        carts.replace(owner, shop, cart(0, sku, 2));
        error(submit(owner, checkout(legacy, 1, line(sku, 2))), 409, "ORDER_COMMAND_CONFLICT");
        submit(customer, request()).andExpect(status().isCreated());
        error(submit(owner, request()), 409, "ORDER_COMMAND_CONFLICT");
        error(write("", place(command, line(sku, 2))), 409, "ORDER_COMMAND_CONFLICT");
        fetch(owner, INDEX).andExpect(jsonPath("$.items").isEmpty());
        for (UUID id : List.of(legacy, command, UUID.randomUUID())) {
            for (String suffix : List.of("", "/placement")) {
                error(fetch(owner, orders + "/" + id + suffix), 404, "ORDER_NOT_FOUND");
            }
        }
        assertThat(carts.get(owner, shop).version()).isOne();
        UUID own = UUID.randomUUID();
        carts.replace(owner, shop, cart(1, sku, 1));
        submit(owner, checkout(own, 2, line(sku, 1))).andExpect(status().isCreated());
        ok(write("/" + own + "/cancel", action(0, ",\"reason\":\"private reason\"")));
        fetch(owner, INDEX)
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].status").value("CANCELLED"));
        error(fetch(customer, orders + "/" + own), 404, "ORDER_NOT_FOUND");
        assertThat(reserved()).isEqualTo(4);
    }

    @Test
    void independentShopCartsAndPrivateOrderIds() throws Exception {
        UUID other = InventoryMigrationIT.shop(jdbc, owner);
        jdbc.update("UPDATE shops SET status='ACTIVE',visibility='PUBLIC' WHERE id=?", other);
        UUID item = stock(other, "TWO", 2);
        var saved = carts.replace(customer, other, cart(0, item, 1));
        submit(customer, request()).andExpect(status().isCreated());
        assertThat(carts.get(customer, other)).isEqualTo(saved);
        var second = UUID.randomUUID();
        var otherPath = orders.replace(shop.toString(), other.toString());
        asCustomer(
                        post(otherPath)
                                .header(SUBJECT, customer)
                                .contentType("application/json")
                                .content(checkout(second, 1, line(item, 1))),
                        customer,
                        CREATE)
                .andExpect(status().isCreated());
        for (String suffix : List.of("", "/placement")) {
            error(fetch(customer, orders + "/" + second + suffix), 404, "ORDER_NOT_FOUND");
            error(fetch(customer, otherPath + "/" + command + suffix), 404, "ORDER_NOT_FOUND");
        }
        fetch(customer, INDEX)
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].shopId").value(other.toString()));
    }

    @Test
    void paginatesOnlyOwnOrders() throws Exception {
        submit(customer, request()).andExpect(status().isCreated());
        UUID item = stock("MANY", 24);
        for (int i = 0; i < 24; i++) {
            var cart = carts.replace(customer, shop, cart(2 + i * 2, item, 1));
            submit(customer, checkout(UUID.randomUUID(), cart.version(), line(item, 1)))
                    .andExpect(status().isCreated());
        }
        fetch(customer, INDEX)
                .andExpect(jsonPath("$.items.length()").value(24))
                .andExpect(jsonPath("$.hasNext").value(true));
        fetch(customer, INDEX + "?page=1")
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].orderId").value(command.toString()))
                .andExpect(jsonPath("$.hasNext").value(false));
        fetch(customer, INDEX + "?page=-1").andExpect(status().isBadRequest());
    }
}
