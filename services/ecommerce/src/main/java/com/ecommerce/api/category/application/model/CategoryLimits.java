package com.ecommerce.api.category.application.model;

public record CategoryLimits(int maxDepth) {
    public static final int NAME_LENGTH = 200;
    public static final int SLUG_LENGTH = 200;
    public static final int DESCRIPTION_LENGTH = 4000;
    public static final int SEARCH_LENGTH = 200;
    public static final int PAGE_SIZE = 100;

    public CategoryLimits {
        if (maxDepth < 1 || maxDepth > 64) throw new IllegalArgumentException("Category max depth must be 1..64.");
    }
}
