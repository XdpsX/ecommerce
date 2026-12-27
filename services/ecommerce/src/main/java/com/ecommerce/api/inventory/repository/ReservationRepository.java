package com.ecommerce.api.inventory.repository;

import static com.ecommerce.api.generated.jooq.tables.InventoryBalances.INVENTORY_BALANCES;
import static com.ecommerce.api.generated.jooq.tables.InventoryOrderAllocations.INVENTORY_ORDER_ALLOCATIONS;
import static com.ecommerce.api.generated.jooq.tables.InventoryOrderEvents.INVENTORY_ORDER_EVENTS;
import static org.jooq.impl.DSL.val;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.inventory.repository.InventoryRepository.Balance;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ReservationRepository {
    private final DSLContext dsl;

    public Map<UUID, Balance> lockBalances(UUID shopId, Collection<UUID> skuIds) {
        var b = INVENTORY_BALANCES;
        return dsl.select(b.SKU_ID, b.ON_HAND, b.RESERVED, b.VERSION)
                .from(b)
                .where(b.SHOP_ID.eq(shopId), b.SKU_ID.in(skuIds))
                .orderBy(b.SKU_ID)
                .forUpdate()
                .fetchMap(b.SKU_ID, row -> new Balance(row.value2(), row.value3(), row.value4()));
    }

    public void allocate(UUID shopId, UUID orderId, Map<UUID, Integer> quantities) {
        var a = INVENTORY_ORDER_ALLOCATIONS;
        var rows = quantities.entrySet().stream()
                .map(line -> {
                    var row = dsl.newRecord(a);
                    row.setShopId(shopId);
                    row.setOrderId(orderId);
                    row.setSkuId(line.getKey());
                    row.setQuantity(line.getValue());
                    row.setState("RESERVED");
                    return row;
                })
                .toList();
        dsl.batchInsert(rows).execute();
    }

    public int resolve(UUID shopId, UUID orderId, String state) {
        var a = INVENTORY_ORDER_ALLOCATIONS;
        var order = a.SHOP_ID.eq(shopId).and(a.ORDER_ID.eq(orderId));
        var skuIds = dsl.select(a.SKU_ID).from(a).where(order).fetch(a.SKU_ID);
        if (skuIds.isEmpty() || lockBalances(shopId, skuIds).size() != skuIds.size())
            throw new IllegalStateException("Missing inventory allocation or balance.");
        int changed = dsl.update(a)
                .set(a.STATE, state)
                .where(order, a.STATE.eq("RESERVED"))
                .execute();
        if (changed != skuIds.size()) throw new IllegalStateException("Inventory allocation already resolved.");
        return changed;
    }

    public void apply(
            UUID shopId, UUID orderId, UUID commandId, String operation, int expected, UUID actor, Instant at) {
        var a = INVENTORY_ORDER_ALLOCATIONS;
        var b = INVENTORY_BALANCES;
        var e = INVENTORY_ORDER_EVENTS;
        var after = operation.equals("CONSUME") ? b.ON_HAND.minus(a.QUANTITY) : b.ON_HAND;
        var reserved = operation.equals("RESERVE") ? b.RESERVED.plus(a.QUANTITY) : b.RESERVED.minus(a.QUANTITY);
        int events = dsl.insertInto(
                        e,
                        e.SHOP_ID,
                        e.ORDER_ID,
                        e.COMMAND_ID,
                        e.SKU_ID,
                        e.OPERATION,
                        e.QUANTITY,
                        e.QUANTITY_BEFORE,
                        e.QUANTITY_AFTER,
                        e.RESERVED_BEFORE,
                        e.RESERVED_AFTER,
                        e.VERSION_AFTER,
                        e.CREATED_AT,
                        e.CREATED_BY)
                .select(dsl.select(
                                a.SHOP_ID,
                                a.ORDER_ID,
                                val(commandId),
                                a.SKU_ID,
                                val(operation),
                                a.QUANTITY,
                                b.ON_HAND,
                                after,
                                b.RESERVED,
                                reserved,
                                b.VERSION.plus(1L),
                                val(at.atOffset(ZoneOffset.UTC)),
                                val(actor))
                        .from(a)
                        .join(b)
                        .on(a.SHOP_ID.eq(b.SHOP_ID), a.SKU_ID.eq(b.SKU_ID))
                        .where(a.SHOP_ID.eq(shopId), a.ORDER_ID.eq(orderId)))
                .execute();
        int changed = dsl.update(b)
                .set(b.ON_HAND, e.QUANTITY_AFTER)
                .set(b.RESERVED, e.RESERVED_AFTER)
                .set(b.VERSION, e.VERSION_AFTER)
                .set(b.UPDATED_AT, e.CREATED_AT)
                .set(b.UPDATED_BY, e.CREATED_BY)
                .from(e)
                .where(
                        e.SHOP_ID.eq(shopId),
                        e.ORDER_ID.eq(orderId),
                        e.COMMAND_ID.eq(commandId),
                        b.SHOP_ID.eq(e.SHOP_ID),
                        b.SKU_ID.eq(e.SKU_ID),
                        b.VERSION.plus(1L).eq(e.VERSION_AFTER))
                .execute();
        if (expected == 0 || events != expected || changed != expected)
            throw new IllegalStateException("Inventory effect count mismatch.");
    }
}
