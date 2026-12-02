package com.ecommerce.api.variantoption.application.model;

import java.util.List;

public record VariantOptionPage(
        List<VariantOptionSummary> content, long totalElements, int totalPages, int number, int size) {
    public VariantOptionPage {
        content = List.copyOf(content);
    }
}
