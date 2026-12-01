package com.ecommerce.api.brand.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class BrandSlugPolicyTest {
    @Test
    void suggestsVietnameseAsciiSlugAndBoundedCandidates() {
        assertThat(BrandSlugPolicy.base("Đồ uống Việt Nam")).isEqualTo("do-uong-viet-nam");
        assertThat(BrandSlugPolicy.candidates("acme"))
                .hasSize(101)
                .startsWith("acme", "acme-1", "acme-2")
                .endsWith("acme-100");
    }

    @Test
    void truncatesGeneratedSlugStemToFitSuffixWithoutTruncatingManualSlug() {
        String base = "a".repeat(100);
        assertThat(BrandSlugPolicy.base(base)).hasSize(100);
        assertThat(BrandSlugPolicy.candidates(base).get(1)).hasSize(100).endsWith("-1");
        assertThat(BrandSlugPolicy.valid("a".repeat(101))).isFalse();
        assertThat(BrandSlugPolicy.valid("a".repeat(100))).isTrue();
    }
}
