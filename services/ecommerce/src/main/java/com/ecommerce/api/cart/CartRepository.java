package com.ecommerce.api.cart;

import static com.ecommerce.api.generated.jooq.tables.CustomerCartLines.CUSTOMER_CART_LINES;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.shared.error.BusinessException;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
class CartRepository {
    private final DSLContext dsl;

    record Saved(UUID productId, UUID skuId, int quantity, Long observed) {}

    record Import(String payload, long resultingVersion) {}

    CartView.Index index(UUID subject, int page) {
        var rows = dsl.fetch("""
 SELECT c.shop_id,CASE WHEN h.status='ACTIVE' AND h.visibility='PUBLIC' THEN h.name END,
 (SELECT count(*) FROM customer_cart_lines l WHERE l.subject=c.subject AND l.shop_id=c.shop_id)
 FROM customer_carts c JOIN shops h ON h.id=c.shop_id
 WHERE c.subject=? AND EXISTS (SELECT 1 FROM customer_cart_lines l WHERE l.subject=c.subject AND l.shop_id=c.shop_id)
 ORDER BY c.shop_id LIMIT 25 OFFSET ?
 """, subject, 24L * page).into(CartView.Summary.class);
        return new CartView.Index(rows.subList(0, Math.min(rows.size(), 24)), rows.size() > 24);
    }

    long lock(UUID subject, UUID shopId) {
        dsl.execute("""
 INSERT INTO customer_carts(subject,shop_id) SELECT ?,id FROM shops WHERE id=?
 ON CONFLICT DO NOTHING
 """, subject, shopId);
        return dsl.fetchOptional(
                        "SELECT version FROM customer_carts WHERE subject=? AND shop_id=? FOR UPDATE", subject, shopId)
                .map(r -> r.get(0, Long.class))
                .orElseThrow(CartInput::invalid);
    }

    long version(UUID subject, UUID shopId) {
        return dsl.fetchOptional("SELECT version FROM customer_carts WHERE subject=? AND shop_id=?", subject, shopId)
                .map(r -> r.get(0, Long.class))
                .orElse(0L);
    }

    Map<UUID, Saved> lines(UUID subject, UUID shopId) {
        var saved = new LinkedHashMap<UUID, Saved>();
        for (var line : dsl.fetch("""
 SELECT s.product_id,l.sku_id,l.quantity,l.observed_unit_price FROM customer_cart_lines l
 JOIN skus s ON s.shop_id=l.shop_id AND s.id=l.sku_id
 WHERE l.subject=? AND l.shop_id=? ORDER BY l.sku_id
 """, subject, shopId).into(Saved.class)) saved.put(line.skuId(), line);
        return saved;
    }

    void clearAndAdvance(UUID subject, UUID shopId, long expectedVersion) {
        int count = dsl.execute(
                "UPDATE customer_carts SET version=version+1 WHERE subject=? AND shop_id=? AND version=?",
                subject,
                shopId,
                expectedVersion);
        if (count != 1) throw new BusinessException(CartError.CART_VERSION_CONFLICT);
        dsl.execute("DELETE FROM customer_cart_lines WHERE subject=? AND shop_id=?", subject, shopId);
    }

    void save(UUID subject, CartView cart) {
        clearAndAdvance(subject, cart.shopId(), cart.version() - 1);
        if (cart.lines().isEmpty()) return;
        var l = CUSTOMER_CART_LINES;
        var insert = dsl.insertInto(l, l.SUBJECT, l.SHOP_ID, l.SKU_ID, l.QUANTITY, l.OBSERVED_UNIT_PRICE);
        for (var line : cart.lines())
            insert.values(
                    subject,
                    cart.shopId(),
                    line.skuId(),
                    line.quantity(),
                    line.observedUnitPrice() == null ? null : Long.valueOf(line.observedUnitPrice()));
        insert.execute();
    }

    Import findImport(UUID subject, UUID shopId, UUID importId) {
        return dsl.fetchOptional("""
 SELECT payload,resulting_version FROM customer_cart_imports WHERE subject=? AND shop_id=? AND import_id=?
 """, subject, shopId, importId)
                .map(r -> r.into(Import.class))
                .orElse(null);
    }

    void recordImport(UUID subject, CartView.ImportReceipt receipt, String payload) {
        dsl.execute("""
 INSERT INTO customer_cart_imports(subject,shop_id,import_id,payload,resulting_version) VALUES (?,?,?,?,?)
 """, subject, receipt.shopId(), receipt.importId(), payload, receipt.resultingVersion());
    }
}
