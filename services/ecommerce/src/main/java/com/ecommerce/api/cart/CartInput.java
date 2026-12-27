package com.ecommerce.api.cart;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;

import tools.jackson.databind.JsonNode;

public record CartInput(long expectedVersion, UUID importId, Map<UUID, Line> lines) {
    public record Line(UUID productId, UUID skuId, int quantity) {}

    public static CartInput quote(JsonNode body) {
        if (body.size() != 1) throw invalid();
        return new CartInput(0, null, lines(body));
    }

    public static CartInput update(JsonNode body) {
        if (body.size() != 2) throw invalid();
        return new CartInput(version(body), null, lines(body));
    }

    public static CartInput guest(JsonNode body) {
        if (body.size() != 3 || body.path("lines").isEmpty()) throw invalid();
        return new CartInput(version(body), id(body.path("importId")), lines(body));
    }

    private static long version(JsonNode body) {
        var value = body.path("expectedVersion");
        if (!value.isIntegralNumber() || !value.canConvertToLong() || value.longValue() < 0) throw invalid();
        return value.longValue();
    }

    private static Map<UUID, Line> lines(JsonNode body) {
        var array = body.path("lines");
        if (!array.isArray() || array.size() > 50) throw invalid();
        Map<UUID, Line> result = new LinkedHashMap<>();
        for (var item : array) {
            var value = item.path("quantity");
            if (item.size() != 3
                    || !value.isIntegralNumber()
                    || !value.canConvertToInt()
                    || value.intValue() < 1
                    || value.intValue() > 999) throw invalid();
            var line = new Line(id(item.path("productId")), id(item.path("skuId")), value.intValue());
            if (result.put(line.skuId(), line) != null) throw invalid();
        }
        return result;
    }

    private static UUID id(JsonNode value) {
        if (!value.isString()) throw invalid();
        try {
            UUID id = UUID.fromString(value.stringValue());
            if (!id.toString().equalsIgnoreCase(value.stringValue())) throw invalid();
            return id;
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
    }

    static BusinessException invalid() {
        return new BusinessException(CommonError.BAD_REQUEST);
    }
}
