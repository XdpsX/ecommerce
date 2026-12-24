package com.ecommerce.api.product.dto;

import java.util.UUID;

import com.ecommerce.api.shared.model.Status;
import com.ecommerce.api.shared.model.Visibility;

public record ProductBrandReference(UUID id, String name, Status status, Visibility visibility, boolean assignable) {}
