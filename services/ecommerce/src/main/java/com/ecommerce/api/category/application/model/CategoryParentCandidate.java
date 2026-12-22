package com.ecommerce.api.category.application.model;

import java.util.List;
import java.util.UUID;

public record CategoryParentCandidate(UUID id, String name, List<String> breadcrumb, int depth, long version) {}
