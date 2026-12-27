package com.ecommerce.api.order.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;

import org.hibernate.validator.constraints.CodePointLength;

import com.ecommerce.api.order.dto.OrderView.Payment;
import com.ecommerce.api.order.dto.OrderView.Status;

public record OrderListQuery(
        @Min(0) Integer page,
        @Min(1) @Max(100) Integer size,
        UUID orderId,
        @CodePointLength(max = 100) String q,
        Status status,
        Payment paymentStatus,
        Instant createdFrom,
        Instant createdBefore,
        @Pattern(regexp = "createdAt|total") String sort,
        @Pattern(regexp = "asc|desc") String direction) {
    public OrderListQuery {
        page = page == null ? 0 : page;
        size = size == null ? 20 : size;
        q = OrderInput.normalize(q, true);
        sort = sort == null ? "createdAt" : sort;
        direction = direction == null ? "desc" : direction;
        if (createdFrom != null && createdBefore != null && createdFrom.isAfter(createdBefore))
            throw new IllegalArgumentException("Invalid order date range.");
    }
}
