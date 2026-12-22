package com.ecommerce.api.brand.application.model;

import java.util.UUID;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.fasterxml.jackson.annotation.JsonCreator;

public enum BrandLogoAction {
    KEEP,
    SET,
    REMOVE;

    public UUID apply(UUID current, UUID requested) {
        if ((this == SET) != (requested != null)) {
            throw new BusinessException(CommonError.BAD_REQUEST, "The Brand field is invalid: logoAssetId.");
        }
        return switch (this) {
            case KEEP -> current;
            case REMOVE -> null;
            case SET -> requested;
        };
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static BrandLogoAction fromJson(String value) {
        return valueOf(value);
    }
}
