package com.ecommerce.api.category.application.model;

public record CategoryTreeNode(CategoryView category, int depth, boolean effectivelyVisible) {}
