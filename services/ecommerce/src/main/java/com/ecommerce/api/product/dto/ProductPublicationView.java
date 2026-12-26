package com.ecommerce.api.product.dto;

import java.util.List;
import java.util.UUID;

public record ProductPublicationView(
        UUID productId,
        long version,
        ProductPublicationStatus publicationStatus,
        boolean effectivelyVisible,
        List<String> publicationBlockers) {}
