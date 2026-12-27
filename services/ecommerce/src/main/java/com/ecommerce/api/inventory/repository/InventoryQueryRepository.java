package com.ecommerce.api.inventory.repository;

import static com.ecommerce.api.generated.jooq.tables.InventoryAdjustments.INVENTORY_ADJUSTMENTS;
import static com.ecommerce.api.generated.jooq.tables.InventoryBalances.INVENTORY_BALANCES;
import static com.ecommerce.api.generated.jooq.tables.InventoryOrderEvents.INVENTORY_ORDER_EVENTS;
import static com.ecommerce.api.generated.jooq.tables.InventoryReturnEvents.INVENTORY_RETURN_EVENTS;
import static com.ecommerce.api.generated.jooq.tables.Products.PRODUCTS;
import static com.ecommerce.api.generated.jooq.tables.Skus.SKUS;
import static org.jooq.impl.DSL.coalesce;
import static org.jooq.impl.DSL.inline;

import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.generated.jooq.tables.records.InventoryAdjustmentsRecord;
import com.ecommerce.api.inventory.dto.InventoryActivity;
import com.ecommerce.api.inventory.dto.InventoryAdjustmentView;
import com.ecommerce.api.inventory.dto.InventoryHistoryQuery;
import com.ecommerce.api.inventory.dto.InventoryItem;
import com.ecommerce.api.inventory.dto.InventoryListQuery;
import com.ecommerce.api.inventory.dto.InventoryReason;
import com.ecommerce.api.inventory.dto.StockState;
import com.ecommerce.api.shared.model.Status;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class InventoryQueryRepository {
    private final DSLContext dsl;

    private static final Table<?> ITEMS = SKUS.join(PRODUCTS)
            .on(PRODUCTS.ID.eq(SKUS.PRODUCT_ID), PRODUCTS.SHOP_ID.eq(SKUS.SHOP_ID))
            .leftJoin(INVENTORY_BALANCES)
            .on(INVENTORY_BALANCES.SKU_ID.eq(SKUS.ID), INVENTORY_BALANCES.SHOP_ID.eq(SKUS.SHOP_ID));
    private static final Field<Integer> ON_HAND = coalesce(INVENTORY_BALANCES.ON_HAND, 0);
    private static final Field<Integer> RESERVED = coalesce(INVENTORY_BALANCES.RESERVED, 0);
    private static final Field<Long> VERSION = coalesce(INVENTORY_BALANCES.VERSION, 0L);
    private static final Field<?>[] COLUMNS = {
        SKUS.ID,
        SKUS.PRODUCT_ID,
        SKUS.CODE,
        PRODUCTS.NAME,
        SKUS.STATUS,
        ON_HAND,
        RESERVED,
        VERSION,
        INVENTORY_BALANCES.UPDATED_AT,
        INVENTORY_BALANCES.UPDATED_BY
    };

    public Page<InventoryItem> list(UUID shopId, InventoryListQuery query) {
        var where = SKUS.SHOP_ID.eq(shopId);
        if (query.productId() != null) where = where.and(SKUS.PRODUCT_ID.eq(query.productId()));
        if (query.skuStatus() != null)
            where = where.and(SKUS.STATUS.eq(query.skuStatus().name()));
        if (query.stockState() != null)
            where = where.and(query.stockState() == StockState.IN_STOCK ? ON_HAND.gt(0) : ON_HAND.eq(0));
        if (query.q() != null)
            where = where.and(SKUS.CODE.containsIgnoreCase(query.q()).or(PRODUCTS.NAME.containsIgnoreCase(query.q())));

        Field<?> sort = switch (query.sortBy()) {
            case "updatedAt" -> INVENTORY_BALANCES.UPDATED_AT;
            case "onHand" -> ON_HAND;
            default -> SKUS.CODE;
        };
        var order = "asc".equals(query.sortDirection()) ? sort.asc() : sort.desc();
        var page = PageRequest.of(query.page(), query.size());
        long count = dsl.fetchCount(ITEMS, where);
        var content = dsl.select(COLUMNS)
                .from(ITEMS)
                .where(where)
                .orderBy(order.nullsLast(), SKUS.ID.asc())
                .limit(page.getPageSize())
                .offset(page.getOffset())
                .fetch(InventoryQueryRepository::item);
        return new PageImpl<>(content, page, count);
    }

    public Optional<InventoryItem> detail(UUID shopId, UUID skuId) {
        return dsl.select(COLUMNS)
                .from(ITEMS)
                .where(SKUS.SHOP_ID.eq(shopId), SKUS.ID.eq(skuId))
                .fetchOptional(InventoryQueryRepository::item);
    }

    private static InventoryItem item(Record row) {
        var updated = row.get(INVENTORY_BALANCES.UPDATED_AT);
        return new InventoryItem(
                row.get(SKUS.ID),
                row.get(SKUS.PRODUCT_ID),
                row.get(SKUS.CODE),
                row.get(PRODUCTS.NAME),
                Status.valueOf(row.get(SKUS.STATUS)),
                row.get(ON_HAND),
                row.get(RESERVED),
                row.get(ON_HAND) - row.get(RESERVED),
                row.get(VERSION),
                updated == null ? null : updated.toInstant(),
                row.get(INVENTORY_BALANCES.UPDATED_BY));
    }

    public Page<InventoryActivity> activity(UUID shopId, UUID skuId, InventoryHistoryQuery query) {
        var a = INVENTORY_ADJUSTMENTS;
        var e = INVENTORY_ORDER_EVENTS;
        var r = INVENTORY_RETURN_EVENTS;
        var page = PageRequest.of(query.page(), query.size());
        var activity = dsl.select(
                        inline("MANUAL"),
                        a.ID,
                        inline(null, UUID.class),
                        a.REASON,
                        a.NOTE,
                        a.QUANTITY_BEFORE,
                        a.QUANTITY_AFTER,
                        inline(null, Integer.class),
                        inline(null, Integer.class),
                        a.VERSION_AFTER,
                        a.CREATED_AT,
                        a.CREATED_BY,
                        inline(null, UUID.class))
                .from(a)
                .where(a.SHOP_ID.eq(shopId), a.SKU_ID.eq(skuId))
                .unionAll(dsl.select(
                                inline("ORDER"),
                                e.COMMAND_ID,
                                e.ORDER_ID,
                                e.OPERATION,
                                inline(null, String.class),
                                e.QUANTITY_BEFORE,
                                e.QUANTITY_AFTER,
                                e.RESERVED_BEFORE,
                                e.RESERVED_AFTER,
                                e.VERSION_AFTER,
                                e.CREATED_AT,
                                e.CREATED_BY,
                                inline(null, UUID.class))
                        .from(e)
                        .where(e.SHOP_ID.eq(shopId), e.SKU_ID.eq(skuId)))
                .unionAll(dsl.select(
                                inline("RETURN"),
                                r.COMMAND_ID,
                                r.ORDER_ID,
                                inline("RETURN"),
                                inline(null, String.class),
                                r.QUANTITY_BEFORE,
                                r.QUANTITY_AFTER,
                                r.RESERVED,
                                r.RESERVED,
                                r.VERSION_AFTER,
                                r.CREATED_AT,
                                r.CREATED_BY,
                                r.CASE_ID)
                        .from(r)
                        .where(r.SHOP_ID.eq(shopId), r.SKU_ID.eq(skuId)));
        long count = dsl.fetchCount(activity);
        var content = activity.orderBy(a.VERSION_AFTER.desc())
                .limit(page.getPageSize())
                .offset(page.getOffset())
                .fetch(row -> new InventoryActivity(
                        row.value1(),
                        row.value2(),
                        row.value3(),
                        row.value4(),
                        row.value5(),
                        row.value6(),
                        row.value7(),
                        row.value8(),
                        row.value9(),
                        row.value10(),
                        row.value11().toInstant(),
                        row.value12(),
                        row.value13()));
        return new PageImpl<>(content, page, count);
    }

    public Page<InventoryAdjustmentView> history(UUID shopId, UUID skuId, InventoryHistoryQuery query) {
        var a = INVENTORY_ADJUSTMENTS;
        var page = PageRequest.of(query.page(), query.size());
        var where = a.SHOP_ID.eq(shopId).and(a.SKU_ID.eq(skuId));
        long count = dsl.fetchCount(a, where);
        var content = dsl.selectFrom(a)
                .where(where)
                .orderBy(a.VERSION_AFTER.desc())
                .limit(page.getPageSize())
                .offset(page.getOffset())
                .fetch(InventoryQueryRepository::receipt);
        return new PageImpl<>(content, page, count);
    }

    public Optional<InventoryAdjustmentView> receipt(UUID shopId, UUID id) {
        var a = INVENTORY_ADJUSTMENTS;
        return dsl.selectFrom(a)
                .where(a.SHOP_ID.eq(shopId), a.ID.eq(id))
                .fetchOptional(InventoryQueryRepository::receipt);
    }

    private static InventoryAdjustmentView receipt(InventoryAdjustmentsRecord row) {
        return new InventoryAdjustmentView(
                row.getId(),
                row.getSkuId(),
                row.getDelta(),
                InventoryReason.valueOf(row.getReason()),
                row.getNote(),
                row.getQuantityBefore(),
                row.getQuantityAfter(),
                row.getVersionAfter(),
                row.getCreatedAt().toInstant(),
                row.getCreatedBy());
    }
}
