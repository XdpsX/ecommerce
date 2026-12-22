package com.ecommerce.api.shared.text;

import java.text.Normalizer;

public final class TextNormalization {
    private TextNormalization() {}

    public static String trimAndNormalizeNfc(String value) {
        return value == null ? null : Normalizer.normalize(value.trim(), Normalizer.Form.NFC);
    }

    public static String trim(String value) {
        return value == null ? null : value.trim();
    }

    public static String trimToNull(String value) {
        String result = trim(value);
        return result == null || result.isEmpty() ? null : result;
    }

    public static String trimBlankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
