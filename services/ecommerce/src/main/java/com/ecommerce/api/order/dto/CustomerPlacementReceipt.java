package com.ecommerce.api.order.dto;

import java.time.Instant;
import java.util.UUID;

import com.ecommerce.api.order.dto.OrderView.Payment;
import com.ecommerce.api.order.dto.OrderView.Status;

public record CustomerPlacementReceipt(
        UUID orderId,
        UUID shopId,
        Instant placedAt,
        String total,
        String currency,
        Status status,
        Payment paymentStatus) {}
