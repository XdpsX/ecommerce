package com.ecommerce.api.variantoption.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public final class VariantOptionCodePolicy {
    public static final int NAME_LENGTH = 100;
    public static final int CODE_LENGTH = 64;

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SEPARATORS = Pattern.compile("[^a-z0-9]+");
    private static final Pattern VALID = Pattern.compile("^[a-z][a-z0-9]*(_[a-z0-9]+)*$");

    private VariantOptionCodePolicy() {}

    public static boolean valid(String code) {
        return code != null
                && code.length() <= CODE_LENGTH
                && VALID.matcher(code).matches();
    }

    public static boolean wellFormedUnicode(String value) {
        if (value == null) return true;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (Character.isHighSurrogate(character)) {
                if (++index >= value.length() || !Character.isLowSurrogate(value.charAt(index))) return false;
            } else if (Character.isLowSurrogate(character)) return false;
        }
        return true;
    }

    public static List<String> candidates(String name, boolean option) {
        String prefix = option ? "option" : "value";
        String transliterated = name.replace('\u0110', 'D').replace('\u0111', 'd');
        String decomposed = Normalizer.normalize(transliterated, Normalizer.Form.NFD);
        String ascii = MARKS.matcher(decomposed).replaceAll("").toLowerCase(Locale.ROOT);
        String stem = SEPARATORS.matcher(ascii).replaceAll("_").replaceAll("^_+|_+$", "");
        if (stem.isEmpty()) stem = prefix;
        if (Character.isDigit(stem.charAt(0))) stem = prefix + "_" + stem;
        stem = shorten(stem, CODE_LENGTH);
        List<String> result = new ArrayList<>(101);
        result.add(stem);
        for (int i = 1; i <= 100; i++) {
            String suffix = "_" + i;
            result.add(shorten(stem, CODE_LENGTH - suffix.length()) + suffix);
        }
        return List.copyOf(result);
    }

    private static String shorten(String value, int max) {
        String shortened = value.substring(0, Math.min(value.length(), max));
        return shortened.replaceAll("_+$", "");
    }
}
