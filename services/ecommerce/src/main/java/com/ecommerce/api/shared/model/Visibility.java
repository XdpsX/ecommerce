package com.ecommerce.api.shared.model;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum Visibility {
    PUBLIC,
    PRIVATE;

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static Visibility fromJson(String value) {
        return valueOf(value);
    }
}
