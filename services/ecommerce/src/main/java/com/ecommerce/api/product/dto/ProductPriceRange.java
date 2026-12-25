package com.ecommerce.api.product.dto;

import java.time.Instant;

public record ProductPriceRange(String min, String max, String currency, Instant asOf) {}
