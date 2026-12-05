package com.ecommerce.api.shop.application.model;

import java.util.List;

public record ShopPage(List<ShopView> content, long totalElements, int totalPages, int number, int size) {}
