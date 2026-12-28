package com.ecommerce.api.order.dto;

import jakarta.validation.Valid;

import com.fasterxml.jackson.annotation.JsonCreator;

import tools.jackson.databind.JsonNode;

public record CustomerPlacement(
        long expectedCartVersion, @Valid OrderInput.Placement placement) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static CustomerPlacement parse(JsonNode body) {
        var version = body.path("expectedCartVersion");
        OrderInput.require(version.isIntegralNumber() && version.canConvertToLong() && version.longValue() >= 0);
        return new CustomerPlacement(version.longValue(), OrderInput.Placement.parse(body, true));
    }
}
