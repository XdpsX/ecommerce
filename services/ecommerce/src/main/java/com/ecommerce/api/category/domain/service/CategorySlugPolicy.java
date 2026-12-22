package com.ecommerce.api.category.domain.service;

import com.ecommerce.api.shared.text.SlugSupport;

public final class CategorySlugPolicy {
    private static final int MAX_LENGTH = 200;

    private CategorySlugPolicy() {}

    public static String suggest(String name) {
        return SlugSupport.base(name, MAX_LENGTH);
    }

    public static boolean valid(String slug) {
        return SlugSupport.valid(slug, MAX_LENGTH);
    }
}
