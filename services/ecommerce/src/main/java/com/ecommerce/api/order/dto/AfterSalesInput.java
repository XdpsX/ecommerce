package com.ecommerce.api.order.dto;

import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;

import org.hibernate.validator.constraints.CodePointLength;

import com.fasterxml.jackson.annotation.JsonCreator;

import tools.jackson.databind.JsonNode;

public final class AfterSalesInput {
    private AfterSalesInput() {}

    public record Open(
            UUID caseId,
            UUID orderId,
            long expectedOrderVersion,
            @NotNull @CodePointLength(max = 500) String reason,
            Boolean noCodCollectedConfirmed) {
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static Open parse(JsonNode body) {
            OrderInput.fields(
                    body, Set.of("caseId", "orderId", "expectedOrderVersion", "reason", "noCodCollectedConfirmed"));
            return new Open(
                    OrderInput.uuid(body.path("caseId")),
                    OrderInput.uuid(body.path("orderId")),
                    version(body.path("expectedOrderVersion")),
                    OrderInput.text(body, "reason", false),
                    confirmation(body));
        }
    }

    public record Cancel(
            UUID commandId,
            long expectedVersion,
            @NotNull @CodePointLength(max = 500) String reason) {
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static Cancel parse(JsonNode body) {
            OrderInput.fields(body, Set.of("commandId", "expectedVersion", "reason"));
            return new Cancel(
                    OrderInput.uuid(body.path("commandId")),
                    version(body.path("expectedVersion")),
                    OrderInput.text(body, "reason", false));
        }
    }

    private static Boolean confirmation(JsonNode body) {
        if (!body.has("noCodCollectedConfirmed")) return null;
        OrderInput.require(OrderInput.confirmed(body.path("noCodCollectedConfirmed")));
        return true;
    }

    private static long version(JsonNode node) {
        OrderInput.require(node.isIntegralNumber() && node.canConvertToLong() && node.longValue() >= 0);
        return node.longValue();
    }

    public record Line(UUID skuId, int restockQuantity) {}

    public record Receive(
            UUID commandId,
            long expectedVersion,
            boolean allUnitsReceived,
            @NotNull @CodePointLength(max = 500) String inspectionNote,
            List<Line> lines,
            Boolean noCodCollectedConfirmed) {
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static Receive parse(JsonNode body) {
            OrderInput.fields(
                    body,
                    Set.of(
                            "commandId",
                            "expectedVersion",
                            "allUnitsReceived",
                            "inspectionNote",
                            "lines",
                            "noCodCollectedConfirmed"));
            var nodes = body.path("lines");
            OrderInput.require(OrderInput.confirmed(body.path("allUnitsReceived"))
                    && nodes.isArray()
                    && nodes.size() > 0
                    && nodes.size() <= 50);
            var lines = new TreeMap<UUID, Line>();
            for (var node : nodes) {
                OrderInput.fields(node, Set.of("skuId", "restockQuantity"));
                var id = OrderInput.uuid(node.path("skuId"));
                var count = node.path("restockQuantity");
                OrderInput.require(count.isIntegralNumber()
                        && count.canConvertToInt()
                        && count.intValue() >= 0
                        && count.intValue() <= 999
                        && !lines.containsKey(id));
                lines.put(id, new Line(id, count.intValue()));
            }
            return new Receive(
                    OrderInput.uuid(body.path("commandId")),
                    version(body.path("expectedVersion")),
                    true,
                    OrderInput.text(body, "inspectionNote", false),
                    List.copyOf(lines.values()),
                    confirmation(body));
        }
    }

    public record Refund(
            UUID commandId,
            long expectedVersion,
            boolean refundCompleted,
            @NotNull @CodePointLength(max = 100) String externalReference,
            @CodePointLength(max = 500) String note) {
        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static Refund parse(JsonNode body) {
            OrderInput.fields(
                    body, Set.of("commandId", "expectedVersion", "refundCompleted", "externalReference", "note"));
            OrderInput.require(OrderInput.confirmed(body.path("refundCompleted")));
            return new Refund(
                    OrderInput.uuid(body.path("commandId")),
                    version(body.path("expectedVersion")),
                    true,
                    OrderInput.text(body, "externalReference", true),
                    OrderInput.text(body, "note", false));
        }
    }
}
