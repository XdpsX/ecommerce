package com.ecommerce.api.order.dto;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.order.dto.OrderView.Action;
import com.ecommerce.api.shared.text.TextNormalization;
import com.fasterxml.jackson.annotation.JsonCreator;

import tools.jackson.databind.JsonNode;

public final class OrderInput {
    private OrderInput() {}

    public record Item(
            UUID skuId,
            @Min(1) @Max(999) int quantity,
            @Pattern(regexp = "0|[1-9][0-9]{0,11}") String expectedUnitPrice) {}

    public record Placement(
            UUID orderId,
            @NotNull @CodePointLength(max = 100) String recipientName,
            @NotNull @CodePointLength(max = 32) String phone,
            @NotNull @CodePointLength(max = 500) String address,
            @CodePointLength(max = 500) String note,
            @Size(min = 1, max = 50) List<@Valid Item> lines) {

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        static Placement parse(JsonNode body) {
            return parse(body, false);
        }

        static Placement parse(JsonNode body, boolean checkout) {
            var allowed = new HashSet<>(Set.of("orderId", "recipientName", "phone", "address", "note", "lines"));
            if (checkout) allowed.add("expectedCartVersion");
            fields(body, allowed);
            var input = body.path("lines");
            require(input.isArray() && input.size() <= 50);
            var lines = new ArrayList<Item>();
            var ids = new HashSet<UUID>();
            for (var line : input) {
                fields(line, Set.of("skuId", "quantity", "expectedUnitPrice"));
                UUID skuId = uuid(line.path("skuId"));
                var quantity = line.path("quantity");
                var price = line.path("expectedUnitPrice");
                require(ids.add(skuId)
                        && quantity.isIntegralNumber()
                        && quantity.canConvertToInt()
                        && price.isString());
                lines.add(new Item(skuId, quantity.intValue(), price.stringValue()));
            }
            lines.sort(Comparator.comparing(Item::skuId));
            return new Placement(
                    uuid(body.path("orderId")),
                    text(body, "recipientName", true),
                    text(body, "phone", true),
                    text(body, "address", true),
                    text(body, "note", false),
                    lines);
        }
    }

    public record Command(
            UUID commandId, long expectedVersion, Action action, String carrier, String tracking, String reason) {
        public static Command parse(JsonNode body, Action action) {
            var allowed = new HashSet<>(Set.of("commandId", "expectedVersion"));
            switch (action) {
                case SHIP -> {
                    allowed.addAll(Set.of("handoverConfirmed", "carrier", "tracking"));
                    require(confirmed(body.path("handoverConfirmed")));
                }
                case DELIVER -> {
                    allowed.add("deliveryAndCollectionConfirmed");
                    require(confirmed(body.path("deliveryAndCollectionConfirmed")));
                }
                case CANCEL -> allowed.add("reason");
                case CONFIRM -> {}
                default -> throw new IllegalArgumentException("Invalid order action.");
            }
            fields(body, allowed);
            var version = body.path("expectedVersion");
            require(version.isIntegralNumber() && version.canConvertToLong() && version.longValue() >= 0);
            String reason = text(body, "reason", false);
            String carrier = text(body, "carrier", true);
            String tracking = text(body, "tracking", true);
            require(action != Action.CANCEL || reason != null);
            require(within(reason, 500) && within(carrier, 100) && within(tracking, 100));
            return new Command(uuid(body.path("commandId")), version.longValue(), action, carrier, tracking, reason);
        }
    }

    static boolean confirmed(JsonNode node) {
        return node.isBoolean() && node.booleanValue();
    }

    private static boolean within(String text, int max) {
        return text == null || text.codePointCount(0, text.length()) <= max;
    }

    static UUID uuid(JsonNode node) {
        require(node.isString());
        UUID id = UUID.fromString(node.stringValue());
        require(id.toString().equalsIgnoreCase(node.stringValue()));
        return id;
    }

    static void fields(JsonNode input, Set<String> allowed) {
        require(input.isObject() && allowed.containsAll(input.propertyNames()));
    }

    static String text(JsonNode body, String name, boolean singleLine) {
        var node = body.get(name);
        if (node == null || node.isNull()) return null;
        require(node.isString());
        return normalize(node.stringValue(), singleLine);
    }

    static String normalize(String value, boolean singleLine) {
        if (value == null) return null;
        require(value.codePoints()
                .noneMatch(c -> c == 0 || c >= 0xd800 && c <= 0xdfff || singleLine && Character.isISOControl(c)));
        return TextNormalization.trimBlankToNull(TextNormalization.trimAndNormalizeNfc(value));
    }

    static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid order input.");
    }
}
