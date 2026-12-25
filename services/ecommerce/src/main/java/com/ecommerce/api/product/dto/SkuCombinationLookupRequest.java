package com.ecommerce.api.product.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record SkuCombinationLookupRequest(
        @NotEmpty @Size(max = 100) List<@NotBlank @Size(max = 800) String> combinationKeys) {}
