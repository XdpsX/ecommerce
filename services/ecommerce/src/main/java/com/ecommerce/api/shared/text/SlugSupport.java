package com.ecommerce.api.shared.text;

import java.text.Normalizer;
import java.util.Locale;

public final class SlugSupport {
    public static final String PATTERN = "[a-z0-9]+(?:-[a-z0-9]+)*+";

    private SlugSupport() {}

    public static String base(String name, int maxLength) {
        String vietnamese = name.replace("Đ", "D").replace("đ", "d");
        String value = Normalizer.normalize(vietnamese, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        return truncate(value, maxLength);
    }

    public static boolean valid(String slug, int maxLength) {
        return slug != null && slug.length() <= maxLength && slug.matches(PATTERN);
    }

    public static String truncate(String value, int maxLength) {
        return value.length() <= maxLength
                ? value
                : value.substring(0, maxLength).replaceAll("-+$", "");
    }
}
