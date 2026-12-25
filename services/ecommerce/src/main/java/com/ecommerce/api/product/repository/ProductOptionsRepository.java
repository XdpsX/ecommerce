package com.ecommerce.api.product.repository;

import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.product.dto.ProductOptionsView.Option;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProductOptionsRepository {
    private final DSLContext dsl;

    public List<Option> find(UUID productId) {
        return dsl.fetch(
                        "SELECT vo.id, vo.code, vo.name, vo.status, po.position "
                                + "FROM product_options po JOIN variant_options vo ON vo.id = po.option_id "
                                + "WHERE po.product_id = ? ORDER BY po.position, po.option_id",
                        productId)
                .map(row -> new Option(
                        row.get("id", UUID.class),
                        row.get("code", String.class),
                        row.get("name", String.class),
                        row.get("status", String.class),
                        row.get("position", Integer.class)));
    }

    public boolean hasActiveSkus(UUID productId) {
        return Boolean.TRUE.equals(dsl.fetchValue(
                "SELECT EXISTS (SELECT 1 FROM skus WHERE product_id = ? AND status = 'ACTIVE')", productId));
    }

    public void replace(UUID productId, List<UUID> optionIds) {
        dsl.execute("DELETE FROM product_options WHERE product_id = ?", productId);
        for (int position = 0; position < optionIds.size(); position++) {
            dsl.execute(
                    "INSERT INTO product_options(product_id, option_id, position) VALUES (?, ?, ?)",
                    productId,
                    optionIds.get(position),
                    position);
        }
    }
}
