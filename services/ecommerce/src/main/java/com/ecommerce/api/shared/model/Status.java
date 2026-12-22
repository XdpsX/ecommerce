package com.ecommerce.api.shared.model;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum Status {
    ACTIVE,
    INACTIVE;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static Status fromJson(String value) {
        return valueOf(value);
    }
}
