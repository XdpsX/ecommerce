package com.ecommerce.api.brand.application.model;

import java.util.List;

public record BrandPageData(List<BrandData> content, long totalElements, int page, int size) {}
