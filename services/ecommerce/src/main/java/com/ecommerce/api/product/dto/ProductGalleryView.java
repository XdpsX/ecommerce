package com.ecommerce.api.product.dto;

import java.util.List;
import java.util.UUID;

import com.ecommerce.api.shared.model.PublicMediaImage;

public record ProductGalleryView(UUID productId, long version, List<Entry> entries, int clearedSkuImageCount) {
    public record Entry(UUID id, UUID mediaId, int position, PublicMediaImage image, long skuReferenceCount) {}
}
