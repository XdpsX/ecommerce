package com.ecommerce.api.inventory.repository;

import static com.ecommerce.api.generated.jooq.tables.InventoryAdjustments.INVENTORY_ADJUSTMENTS;
import static com.ecommerce.api.generated.jooq.tables.InventoryBalances.INVENTORY_BALANCES;
import static com.ecommerce.api.generated.jooq.tables.Skus.SKUS;

import java.sql.SQLException;
import java.time.ZoneOffset;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.inventory.dto.InventoryAdjustmentView;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class InventoryRepository {
    private final DSLContext dsl;

    public record Balance(int onHand, int reserved, long version) {}

    public void setLocalWriteTimeouts() {
        dsl.execute("SET LOCAL lock_timeout = '2s'");
        dsl.execute("SET LOCAL statement_timeout = '10s'");
    }

    public boolean skuExists(UUID shopId, UUID skuId) {
        return dsl.fetchExists(SKUS, SKUS.SHOP_ID.eq(shopId).and(SKUS.ID.eq(skuId)));
    }

    public Balance lockBalance(UUID shopId, UUID skuId) {
        var b = INVENTORY_BALANCES;
        dsl.insertInto(b, b.SHOP_ID, b.SKU_ID)
                .values(shopId, skuId)
                .onConflict(b.SKU_ID)
                .doNothing()
                .execute();
        var row = dsl.select(b.ON_HAND, b.RESERVED, b.VERSION)
                .from(b)
                .where(b.SHOP_ID.eq(shopId), b.SKU_ID.eq(skuId))
                .forUpdate()
                .fetchSingle();
        return new Balance(row.value1(), row.value2(), row.value3());
    }

    public void recordAdjustment(UUID shopId, InventoryAdjustmentView receipt) {
        var b = INVENTORY_BALANCES;
        var timestamp = receipt.createdAt().atOffset(ZoneOffset.UTC);
        int changed = dsl.update(b)
                .set(b.ON_HAND, receipt.quantityAfter())
                .set(b.VERSION, receipt.versionAfter())
                .set(b.UPDATED_AT, timestamp)
                .set(b.UPDATED_BY, receipt.createdBy())
                .where(b.SHOP_ID.eq(shopId), b.SKU_ID.eq(receipt.skuId()), b.VERSION.eq(receipt.versionAfter() - 1))
                .execute();
        if (changed != 1) throw new IllegalStateException("Locked inventory balance changed.");

        var a = INVENTORY_ADJUSTMENTS;
        dsl.insertInto(a)
                .set(a.SHOP_ID, shopId)
                .set(a.ID, receipt.id())
                .set(a.SKU_ID, receipt.skuId())
                .set(a.DELTA, receipt.delta())
                .set(a.REASON, receipt.reason().name())
                .set(a.NOTE, receipt.note())
                .set(a.QUANTITY_BEFORE, receipt.quantityBefore())
                .set(a.QUANTITY_AFTER, receipt.quantityAfter())
                .set(a.VERSION_AFTER, receipt.versionAfter())
                .set(a.CREATED_AT, timestamp)
                .set(a.CREATED_BY, receipt.createdBy())
                .execute();
    }

    public static boolean duplicateCommand(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql
                    && "23505".equals(sql.getSQLState())
                    && sql.getMessage() != null
                    && sql.getMessage().contains("\"inventory_adjustments_pk\"")) return true;
        }
        return false;
    }
}
