package com.ecommerce.api.product.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.product.dto.SaleSnapshot;
import com.ecommerce.api.product.dto.SaleSnapshot.Selection;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class SaleCatalog {
    private final DSLContext dsl;

    public boolean lockProducts(UUID shopId, List<UUID> skuIds) {
        return dsl.fetch("""
                SELECT s.id FROM products p JOIN skus s ON s.product_id = p.id AND s.shop_id = p.shop_id
                WHERE p.shop_id = ? AND s.id = ANY(?::uuid[])
                ORDER BY p.id FOR UPDATE OF p
                """, shopId, skuIds.toArray(UUID[]::new)).size() == skuIds.size();
    }

    // Option and value names can change without a Product lock. Read them all in this statement snapshot.
    public Map<UUID, SaleSnapshot> snapshots(UUID shopId, List<UUID> skuIds, Instant pricedAt) {
        var at = pricedAt.atOffset(ZoneOffset.UTC);
        var rows = dsl.fetch("""
                SELECT s.id, s.product_id, p.name, s.code,
                       CASE WHEN s.sale_starts_at <= ?::timestamptz AND ?::timestamptz < s.sale_ends_at THEN s.sale_price
                            ELSE s.base_price END AS price,
                       (p.publication_status = 'PUBLISHED' AND s.status = 'ACTIVE' AND s.base_price IS NOT NULL
                        AND ARRAY(SELECT option_id FROM product_options WHERE product_id = p.id ORDER BY option_id)
                          = ARRAY(SELECT option_id FROM sku_option_values WHERE sku_id = s.id ORDER BY option_id)) AS sellable,
                       o.id AS option_id, o.code AS option_code, o.name AS option_name,
                       v.id AS value_id, v.code AS value_code, v.name AS value_name
                FROM skus s JOIN products p ON p.id = s.product_id AND p.shop_id = s.shop_id
                LEFT JOIN sku_option_values sv ON sv.sku_id = s.id
                LEFT JOIN variant_options o ON o.id = sv.option_id
                LEFT JOIN variant_option_values v ON v.option_id = sv.option_id AND v.id = sv.value_id
                WHERE s.shop_id = ? AND s.id = ANY(?::uuid[]) ORDER BY s.id, o.id
                """, at, at, shopId, skuIds.toArray(UUID[]::new));
        var snapshots = new HashMap<UUID, SaleSnapshot>();
        for (var r : rows) {
            var sku = snapshots.computeIfAbsent(
                    r.get("id", UUID.class),
                    id -> new SaleSnapshot(
                            id,
                            r.get("product_id", UUID.class),
                            r.get("name", String.class),
                            r.get("code", String.class),
                            r.get("price", BigDecimal.class),
                            r.get("sellable", Boolean.class),
                            new ArrayList<>()));
            if (r.get("option_id") != null)
                sku.selections()
                        .add(new Selection(
                                r.get("option_id", UUID.class),
                                r.get("option_code", String.class),
                                r.get("option_name", String.class),
                                r.get("value_id", UUID.class),
                                r.get("value_code", String.class),
                                r.get("value_name", String.class)));
        }
        return snapshots;
    }
}
