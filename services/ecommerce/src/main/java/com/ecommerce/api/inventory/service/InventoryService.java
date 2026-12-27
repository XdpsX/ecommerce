package com.ecommerce.api.inventory.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.inventory.dto.InventoryActivity;
import com.ecommerce.api.inventory.dto.InventoryAdjustmentRequest;
import com.ecommerce.api.inventory.dto.InventoryAdjustmentView;
import com.ecommerce.api.inventory.dto.InventoryHistoryQuery;
import com.ecommerce.api.inventory.dto.InventoryItem;
import com.ecommerce.api.inventory.dto.InventoryListQuery;
import com.ecommerce.api.inventory.exception.InventoryError;
import com.ecommerce.api.inventory.repository.InventoryQueryRepository;
import com.ecommerce.api.inventory.repository.InventoryRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class InventoryService {
    private final InventoryRepository inventory;
    private final InventoryQueryRepository queries;
    private final ShopService shops;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<InventoryItem> list(UUID shopId, InventoryListQuery query, UUID actor) {
        shops.ownedDetail(shopId, actor);
        return queries.list(shopId, query);
    }

    @Transactional(readOnly = true)
    public InventoryItem detail(UUID shopId, UUID skuId, UUID actor) {
        shops.ownedDetail(shopId, actor);
        return queries.detail(shopId, skuId)
                .orElseThrow(() -> new BusinessException(InventoryError.INVENTORY_SKU_NOT_FOUND));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<InventoryAdjustmentView> history(UUID shopId, UUID skuId, InventoryHistoryQuery query, UUID actor) {
        requireSku(shopId, skuId, actor);
        return queries.history(shopId, skuId, query);
    }

    @Transactional(readOnly = true)
    public InventoryAdjustmentView receipt(UUID shopId, UUID id, UUID actor) {
        shops.ownedDetail(shopId, actor);
        return queries.receipt(shopId, id)
                .orElseThrow(() -> new BusinessException(InventoryError.INVENTORY_ADJUSTMENT_NOT_FOUND));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<InventoryActivity> activity(UUID shopId, UUID skuId, InventoryHistoryQuery query, UUID actor) {
        requireSku(shopId, skuId, actor);
        return queries.activity(shopId, skuId, query);
    }

    private void requireSku(UUID shopId, UUID skuId, UUID actor) {
        shops.ownedDetail(shopId, actor);
        if (!inventory.skuExists(shopId, skuId)) throw new BusinessException(InventoryError.INVENTORY_SKU_NOT_FOUND);
    }

    public InventoryAdjustmentView adjust(UUID shopId, UUID skuId, InventoryAdjustmentRequest request, UUID actor) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        try {
            return transaction.execute(status -> {
                inventory.setLocalWriteTimeouts();
                requireSku(shopId, skuId, actor);
                var existing = queries.receipt(shopId, request.adjustmentId());
                if (existing.isPresent()) return replay(existing.get(), skuId, request);

                var balance = inventory.lockBalance(shopId, skuId);
                // A competing request may have committed while we waited for the balance.
                var committed = queries.receipt(shopId, request.adjustmentId());
                if (committed.isPresent()) return replay(committed.get(), skuId, request);

                var receipt = adjustment(skuId, balance, request, actor);
                inventory.recordAdjustment(shopId, receipt);
                return receipt;
            });
        } catch (RuntimeException failure) {
            if (!InventoryRepository.duplicateCommand(failure)) throw failure;
            // Different SKUs can race on the same Shop command key. Reauthorize after rollback.
            return transaction.execute(status -> {
                inventory.setLocalWriteTimeouts();
                requireSku(shopId, skuId, actor);
                var receipt = queries.receipt(shopId, request.adjustmentId()).orElseThrow(() -> failure);
                return replay(receipt, skuId, request);
            });
        }
    }

    private InventoryAdjustmentView adjustment(
            UUID skuId, InventoryRepository.Balance balance, InventoryAdjustmentRequest request, UUID actor) {
        if (balance.version() != request.expectedVersion())
            throw new BusinessException(InventoryError.INVENTORY_VERSION_CONFLICT);
        int delta = request.delta();
        boolean valid = switch (request.reason()) {
            case RESTOCK -> delta > 0;
            case DAMAGE, LOSS -> delta < 0;
            case CORRECTION -> delta != 0 || (balance.version() == 0 && balance.onHand() == 0);
        };
        if (!valid) throw new BusinessException(CommonError.VALIDATION_FAILED);
        long after = (long) balance.onHand() + delta;
        if (after < 0) throw new BusinessException(InventoryError.INVENTORY_INSUFFICIENT_STOCK);
        if (after > Integer.MAX_VALUE) throw new BusinessException(InventoryError.INVENTORY_QUANTITY_LIMIT);
        if (after < balance.reserved()) throw new BusinessException(InventoryError.INVENTORY_RESERVED_STOCK_CONFLICT);
        return new InventoryAdjustmentView(
                request.adjustmentId(),
                skuId,
                delta,
                request.reason(),
                request.note(),
                balance.onHand(),
                (int) after,
                Math.incrementExact(balance.version()),
                clock.instant().truncatedTo(ChronoUnit.MICROS),
                actor);
    }

    private static InventoryAdjustmentView replay(
            InventoryAdjustmentView receipt, UUID skuId, InventoryAdjustmentRequest request) {
        if (!receipt.skuId().equals(skuId)
                || receipt.versionAfter() - 1 != request.expectedVersion()
                || receipt.delta() != request.delta()
                || receipt.reason() != request.reason()
                || !Objects.equals(receipt.note(), request.note())) {
            throw new BusinessException(InventoryError.INVENTORY_COMMAND_CONFLICT);
        }
        return receipt;
    }
}
