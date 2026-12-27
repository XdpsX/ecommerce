package com.ecommerce.api.inventory;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class PublicCatalogIT extends OrderFixture {
    @Test
    void anonymousReadsRespectPublicationAndShopScope() throws Exception {
        UUID product = jdbc.queryForObject("select product_id from skus where id=?", UUID.class, sku);
        String path = "/api/public/shops/" + shop + "/products/" + product;
        mvc.perform(get("/api/public/shops"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].ownerId").doesNotExist());
        mvc.perform(get("/api/public/products?q=one&shopId=" + shop))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.items[0].id").value(product.toString()));
        mvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants[0].id").value(sku.toString()))
                .andExpect(jsonPath("$.variants[0].price").value("123"))
                .andExpect(jsonPath("$.variants[0].available").value(true))
                .andExpect(jsonPath("$.variants[0].code").doesNotExist())
                .andExpect(jsonPath("$.shop.ownerId").doesNotExist());
        mvc.perform(get(path.replace(shop.toString(), UUID.randomUUID().toString())))
                .andExpect(status().isNotFound());
        mvc.perform(post(path)).andExpect(status().isUnauthorized());
        mvc.perform(get(root)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/public/products?page=-1")).andExpect(status().isBadRequest());
        jdbc.update("update products set publication_status='DRAFT'");
        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get("/api/public/products"))
                .andExpect(jsonPath("$.products.items").isEmpty());
        jdbc.update("update products set publication_status='PUBLISHED'");
        jdbc.update("update shops set visibility='PRIVATE'");
        mvc.perform(get(path)).andExpect(status().isNotFound());
        mvc.perform(get("/api/public/products?shopId=" + shop)).andExpect(status().isNotFound());
        mvc.perform(get("/api/public/shops")).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void saleAndReservationChangeDiscoveryWithoutHidingProducts() throws Exception {
        ok(write("", place(command, line(sku, 5))));
        jdbc.update(
                "update skus set sale_price=0,sale_starts_at=now()-interval '1 day',sale_ends_at=now()+interval '1 day'");
        mvc.perform(get("/api/public/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.products.items[0].available").value(false))
                .andExpect(jsonPath("$.products.items[0].price").value("0"));
        mvc.perform(get("/api/public/products?inStock=true"))
                .andExpect(jsonPath("$.products.items").isEmpty());
    }
}
