package com.ecommerce.api.brand.domain.service;

import java.util.ArrayList;
import java.util.List;

import com.ecommerce.api.brand.domain.model.BrandLimits;
import com.ecommerce.api.shared.text.SlugSupport;

/** Brand-local slug rules. Brand slugs intentionally have their own 100-character limit. */
public final class BrandSlugPolicy {
    private static final int MAX_LENGTH = BrandLimits.SLUG_LENGTH;

    private BrandSlugPolicy() {}

    public static String base(String name) {
        return SlugSupport.base(name, MAX_LENGTH);
    }

    public static List<String> candidates(String base) {
        List<String> candidates = new ArrayList<>(101);
        candidates.add(base);
        for (int suffix = 1; suffix <= 100; suffix++) {
            String ending = "-" + suffix;
            candidates.add(SlugSupport.truncate(base, MAX_LENGTH - ending.length()) + ending);
        }
        return List.copyOf(candidates);
    }
}
