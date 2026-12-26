package com.ecommerce.api.inventory.dto;

import java.util.Set;
import java.util.UUID;

import jakarta.validation.constraints.Min;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.shared.text.TextNormalization;
import com.fasterxml.jackson.annotation.JsonCreator;

import tools.jackson.databind.JsonNode;

public record InventoryAdjustmentRequest(
        UUID adjustmentId,
        @Min(0) long expectedVersion,
        @Min(-2147483647) int delta,
        InventoryReason reason,
        @CodePointLength(max = 500) String note) {

    private static final Set<String> FIELDS = Set.of("adjustmentId", "expectedVersion", "delta", "reason", "note");

    public InventoryAdjustmentRequest {
        note = normalize(note);
    }

    // Check JSON token types before Jackson can coerce fractional numbers or enum ordinals.
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static InventoryAdjustmentRequest fromJson(JsonNode body) {
        var version = body.path("expectedVersion");
        var delta = body.path("delta");
        var note = body.get("note");
        if (!body.isObject()
                || !FIELDS.containsAll(body.propertyNames())
                || !body.path("adjustmentId").isString()
                || !body.path("reason").isString()
                || !version.isIntegralNumber()
                || !version.canConvertToLong()
                || !delta.isIntegralNumber()
                || !delta.canConvertToInt()
                || (note != null && !note.isNull() && !note.isString())) {
            throw new IllegalArgumentException("Invalid inventory adjustment.");
        }
        String id = body.get("adjustmentId").stringValue();
        UUID adjustmentId = UUID.fromString(id);
        if (!adjustmentId.toString().equalsIgnoreCase(id)) throw new IllegalArgumentException("Invalid adjustment ID.");
        return new InventoryAdjustmentRequest(
                adjustmentId,
                version.longValue(),
                delta.intValue(),
                InventoryReason.valueOf(body.get("reason").stringValue()),
                note == null || note.isNull() ? null : note.stringValue());
    }

    static String normalize(String text) {
        if (text != null && text.codePoints().anyMatch(c -> c == 0 || c >= 0xD800 && c <= 0xDFFF)) {
            throw new IllegalArgumentException("Invalid Inventory text.");
        }
        return TextNormalization.trimBlankToNull(TextNormalization.trimAndNormalizeNfc(text));
    }
}
