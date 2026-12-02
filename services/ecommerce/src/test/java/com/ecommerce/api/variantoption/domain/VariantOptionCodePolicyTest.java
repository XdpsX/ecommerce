package com.ecommerce.api.variantoption.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class VariantOptionCodePolicyTest {
    @Test
    void transliteratesVietnameseSeparatorsDigitsAndUnicodeFallbacksDeterministically() {
        assertThat(VariantOptionCodePolicy.candidates("Màu sắc", true).getFirst())
                .isEqualTo("mau_sac");
        assertThat(VariantOptionCodePolicy.candidates("Đỏ đậm", false).getFirst())
                .isEqualTo("do_dam");
        assertThat(VariantOptionCodePolicy.candidates("42 Cỡ giày", true).getFirst())
                .isEqualTo("option_42_co_giay");
        assertThat(VariantOptionCodePolicy.candidates("😀東京", true).getFirst()).isEqualTo("option");
        assertThat(VariantOptionCodePolicy.candidates("😀東京", false).getFirst()).isEqualTo("value");
    }

    @Test
    void boundsSuffixCandidatesAndCanonicalSyntax() {
        String longName = "a".repeat(70);
        var candidates = VariantOptionCodePolicy.candidates(longName, true);
        assertThat(candidates).hasSize(101);
        assertThat(candidates.getFirst()).hasSize(64);
        assertThat(candidates.get(9)).endsWith("_9").hasSize(64);
        assertThat(candidates.get(10)).endsWith("_10").hasSize(64);
        assertThat(candidates.get(100)).endsWith("_100").hasSize(64);
        assertThat(candidates).allMatch(VariantOptionCodePolicy::valid);
        assertThat(VariantOptionCodePolicy.valid("Color_1")).isFalse();
        assertThat(VariantOptionCodePolicy.valid("color__1")).isFalse();
    }
}
