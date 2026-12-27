package com.ecommerce.api.order.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AfterSalesView {
    private AfterSalesView() {}

    public enum Kind {
        FAILED_DELIVERY,
        CUSTOMER_RETURN
    }

    public enum State {
        OPEN,
        CANCELLED,
        RECEIVED,
        CLOSED
    }

    public enum Action {
        OPEN,
        CANCEL,
        RECEIVE,
        RECORD_REFUND
    }

    public record Disposition(UUID caseId, String kind, String state, long version) {}

    public record Inspection(UUID skuId, int receivedQuantity, int restockQuantity) {}

    public record Receipt(
            UUID shopId,
            UUID orderId,
            UUID caseId,
            UUID commandId,
            Action action,
            long expectedVersion,
            long resultingVersion,
            Kind kind,
            State state,
            UUID actorId,
            Instant createdAt,
            String reason,
            Boolean noCodCollectedConfirmed,
            String inspectionNote,
            List<Inspection> lines,
            boolean refundRequired,
            String closureReason,
            String refundAmount,
            String currency,
            String externalReference,
            String note) {}

    public record Summary(
            UUID caseId,
            UUID orderId,
            Kind kind,
            State state,
            long version,
            Instant createdAt,
            Instant updatedAt,
            String total,
            String currency,
            String recipientName) {}

    public record Context(
            UUID orderId,
            long version,
            String recipientName,
            String total,
            String currency,
            OrderView.Status status,
            OrderView.Payment paymentStatus,
            List<OrderView.Line> lines,
            Disposition afterSales,
            boolean eligible,
            UUID evidenceId,
            UUID evidenceActor,
            Instant evidenceAt) {}

    public record Detail(UUID caseId, Kind kind, State state, long version, Context order, List<Receipt> timeline) {}
}
