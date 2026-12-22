package com.ecommerce.api.shop.application.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record ShopOwnedPageQuery(
        @Min(0) Integer page,
        @Min(1) @Max(ShopLimits.PAGE_SIZE) Integer size) {
    public ShopOwnedPageQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
    }
}
