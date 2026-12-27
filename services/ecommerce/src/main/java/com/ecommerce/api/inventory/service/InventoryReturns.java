package com.ecommerce.api.inventory.service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.inventory.exception.InventoryError;
import com.ecommerce.api.inventory.repository.ReservationRepository;
import com.ecommerce.api.inventory.repository.ReturnRepository;
import com.ecommerce.api.shared.error.BusinessException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class InventoryReturns {
    private final ReservationRepository balances;
    private final ReturnRepository returns;

    @Transactional(propagation = Propagation.MANDATORY)
    public void restock(
            UUID shopId,
            UUID orderId,
            UUID caseId,
            UUID commandId,
            Map<UUID, Integer> quantities,
            UUID actor,
            Instant at) {
        if (quantities.isEmpty()) return;
        var locked = balances.lockBalances(shopId, quantities.keySet());
        if (locked.size() != quantities.size()) throw new IllegalStateException("Missing historical balance");
        quantities.forEach((sku, quantity) -> {
            if (quantity <= 0) throw new IllegalArgumentException("Expected positive return quantity");
            if ((long) locked.get(sku).onHand() + quantity > Integer.MAX_VALUE)
                throw new BusinessException(InventoryError.AFTER_SALES_STOCK_LIMIT);
        });
        returns.add(shopId, orderId, caseId, commandId, quantities, actor, at);
    }
}
