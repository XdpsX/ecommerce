package com.ecommerce.api.product.dto;

import java.util.List;
import java.util.UUID;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;

public record ProductCategoryReference(
        UUID id, String name, List<String> breadcrumb, Status status, Visibility visibility, boolean assignable) {}
