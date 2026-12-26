package com.ecommerce.api.product.exception;

import com.ecommerce.api.shared.error.BusinessError;
import com.ecommerce.api.shared.error.ErrorCategory;

public enum ProductGalleryError implements BusinessError {
    PRODUCT_GALLERY_ENTRY_IN_USE(ErrorCategory.CONFLICT),
    PRODUCT_GALLERY_MEDIA_IN_USE(ErrorCategory.CONFLICT);

    private final ErrorCategory category;

    ProductGalleryError(ErrorCategory category) {
        this.category = category;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public ErrorCategory category() {
        return category;
    }
}
