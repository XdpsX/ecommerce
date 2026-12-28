package com.ecommerce.api.order.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ecommerce.api.order.dto.OrderView.Payment;
import com.ecommerce.api.order.dto.OrderView.Status;

public final class CustomerOrderView {
    private CustomerOrderView() {}

    public record Index(List<Summary> items, boolean hasNext) {}

    public record Summary(
            UUID orderId,
            UUID shopId,
            Instant placedAt,
            String total,
            String currency,
            Status status,
            Payment paymentStatus) {}

    public record Detail(
            UUID orderId,
            UUID shopId,
            Instant placedAt,
            String total,
            String currency,
            Status status,
            Payment paymentStatus,
            String recipientName,
            String phone,
            String address,
            String note,
            List<Line> lines) {}

    public record Line(
            UUID skuId,
            UUID productId,
            String productName,
            String skuCode,
            List<Selection> selections,
            String unitPrice,
            int quantity,
            String lineTotal) {}

    public record Selection(String optionName, String valueName) {}
}
