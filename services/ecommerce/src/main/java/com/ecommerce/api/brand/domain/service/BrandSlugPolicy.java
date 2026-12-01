package com.ecommerce.api.brand.domain.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Brand-local slug rules. Brand slugs intentionally have their own 100-character limit. */
public final class BrandSlugPolicy {
    private static final int MAX_LENGTH = 100;

    private BrandSlugPolicy() {}

    public static String base(String name) {
        String vietnamese = name.replace("Đ", "D").replace("đ", "d");
        String value = Normalizer.normalize(vietnamese, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        return shorten(value, MAX_LENGTH);
    }

    public static boolean valid(String slug) {
        return slug != null && slug.length() <= MAX_LENGTH && slug.matches("[a-z0-9]+(?:-[a-z0-9]+)*");
    }

    public static List<String> candidates(String base) {
        List<String> candidates = new ArrayList<>(101);
        candidates.add(base);
        for (int suffix = 1; suffix <= 100; suffix++) {
            String ending = "-" + suffix;
            candidates.add(shorten(base, MAX_LENGTH - ending.length()) + ending);
        }
        return List.copyOf(candidates);
    }

    private static String shorten(String value, int limit) {
        if (value.length() <= limit) return value;
        return value.substring(0, limit).replaceAll("-+$", "");
    }
}
