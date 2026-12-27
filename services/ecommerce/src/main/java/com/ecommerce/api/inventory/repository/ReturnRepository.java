package com.ecommerce.api.inventory.repository;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ReturnRepository {
    private final DSLContext dsl;

    public void add(
            UUID shop, UUID order, UUID id, UUID command, Map<UUID, Integer> quantities, UUID actor, Instant at) {
        var time = at.atOffset(ZoneOffset.UTC);
        int changed = dsl.execute("""
WITH changed AS (
 UPDATE inventory_balances b SET on_hand=b.on_hand+i.restock_quantity,
 version=b.version+1,updated_by=?,updated_at=?::timestamptz
 FROM after_sales_inspections i WHERE i.shop_id=? AND i.case_id=? AND i.command_id=?
 AND i.restock_quantity>0 AND b.shop_id=i.shop_id AND b.sku_id=i.sku_id
 RETURNING b.*,i.restock_quantity
)
INSERT INTO inventory_return_events(shop_id,order_id,case_id,command_id,sku_id,quantity,quantity_before,
 quantity_after,reserved,version_after,created_at,created_by)
SELECT shop_id,?,?,?,sku_id,restock_quantity,on_hand-restock_quantity,on_hand,reserved,version,updated_at,updated_by
FROM changed
""", actor, time, shop, id, command, order, id, command);
        if (changed != quantities.size()) throw new IllegalStateException("Inconsistent return effects");
    }
}
