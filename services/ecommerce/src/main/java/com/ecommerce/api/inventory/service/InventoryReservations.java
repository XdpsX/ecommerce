package com.ecommerce.api.inventory.service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.inventory.exception.InventoryError;
import com.ecommerce.api.inventory.repository.ReservationRepository;
import com.ecommerce.api.shared.error.BusinessException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class InventoryReservations {
    private final ReservationRepository reservations;

    public void reserve(UUID shopId, UUID orderId, Map<UUID, Integer> quantities, UUID actor, Instant at) {
        var balances = reservations.lockBalances(shopId, quantities.keySet());
        for (var line : quantities.entrySet()) {
            var balance = balances.get(line.getKey());
            if (balance == null || balance.version() == 0)
                throw new BusinessException(InventoryError.ORDER_OPENING_STOCK_UNVERIFIED);
            if (balance.onHand() - balance.reserved() < line.getValue())
                throw new BusinessException(InventoryError.ORDER_INSUFFICIENT_STOCK);
        }
        reservations.allocate(shopId, orderId, quantities);
        reservations.apply(shopId, orderId, orderId, "RESERVE", quantities.size(), actor, at);
    }

    public void release(UUID shopId, UUID orderId, UUID commandId, UUID actor, Instant at) {
        int count = reservations.resolve(shopId, orderId, "RELEASED");
        reservations.apply(shopId, orderId, commandId, "RELEASE", count, actor, at);
    }

    public void consume(UUID shopId, UUID orderId, UUID commandId, UUID actor, Instant at) {
        int count = reservations.resolve(shopId, orderId, "CONSUMED");
        reservations.apply(shopId, orderId, commandId, "CONSUME", count, actor, at);
    }
}
