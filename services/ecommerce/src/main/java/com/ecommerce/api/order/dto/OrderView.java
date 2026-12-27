package com.ecommerce.api.order.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ecommerce.api.product.dto.SaleSnapshot.Selection;

public final class OrderView {
    private OrderView() {}

    public enum Status {
        PLACED,
        CONFIRMED,
        SHIPPED,
        DELIVERED,
        CANCELLED
    }

    public enum Payment {
        UNCOLLECTED,
        COLLECTED,
        VOIDED
    }

    public enum Action {
        PLACE,
        CONFIRM,
        SHIP,
        DELIVER,
        CANCEL
    }

    public record Summary(
            UUID orderId,
            String recipientName,
            String total,
            String currency,
            Status status,
            Payment paymentStatus,
            long version,
            Instant createdAt,
            Instant updatedAt,
            AfterSalesView.Disposition afterSales,
            UUID updatedBy) {}

    public record Detail(
            UUID orderId,
            String recipientName,
            String total,
            String currency,
            Status status,
            Payment paymentStatus,
            long version,
            Instant createdAt,
            Instant updatedAt,
            AfterSalesView.Disposition afterSales,
            UUID updatedBy,
            String phone,
            String address,
            String note,
            String source,
            Instant pricedAt,
            UUID createdBy,
            List<Line> lines,
            List<Receipt> timeline) {}

    public record Line(
            UUID skuId,
            UUID productId,
            String productName,
            String skuCode,
            List<Selection> selections,
            String unitPrice,
            int quantity,
            String lineTotal) {}

    public record Receipt(
            UUID orderId,
            UUID commandId,
            Action action,
            Long expectedVersion,
            long resultingVersion,
            Status fromStatus,
            Payment fromPaymentStatus,
            Status status,
            Payment paymentStatus,
            UUID actorId,
            Instant createdAt,
            String carrier,
            String tracking,
            String reason) {}
}
