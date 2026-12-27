package com.ecommerce.api.order.adapter.web;

import java.util.Locale;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.order.dto.OrderInput.Command;
import com.ecommerce.api.order.dto.OrderInput.Placement;
import com.ecommerce.api.order.dto.OrderListQuery;
import com.ecommerce.api.order.dto.OrderView.Action;
import com.ecommerce.api.order.dto.OrderView.Detail;
import com.ecommerce.api.order.dto.OrderView.Receipt;
import com.ecommerce.api.order.dto.OrderView.Summary;
import com.ecommerce.api.order.service.OrderService;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/orders")
public class OrderController {
    private final OrderService orders;

    @GetMapping
    PageResponse<Summary> list(
            @PathVariable UUID shopId, @Valid @ModelAttribute OrderListQuery query, JwtAuthenticationToken auth) {
        return PageResponse.from(orders.list(shopId, query, CurrentActor.id(auth)));
    }

    @GetMapping("/{orderId}")
    Detail detail(@PathVariable UUID shopId, @PathVariable UUID orderId, JwtAuthenticationToken auth) {
        return orders.detail(shopId, orderId, CurrentActor.id(auth));
    }

    @GetMapping("/{orderId}/commands/{commandId}")
    Receipt receipt(
            @PathVariable UUID shopId,
            @PathVariable UUID orderId,
            @PathVariable UUID commandId,
            JwtAuthenticationToken auth) {
        return orders.receipt(shopId, orderId, commandId, CurrentActor.id(auth));
    }

    @PostMapping
    Receipt place(@PathVariable UUID shopId, @Valid @RequestBody Placement input, JwtAuthenticationToken auth) {
        return orders.place(shopId, input, CurrentActor.id(auth));
    }

    @PostMapping("/{orderId}/{operation:confirm|ship|deliver|cancel}")
    Receipt process(
            @PathVariable UUID shopId,
            @PathVariable UUID orderId,
            @PathVariable String operation,
            @RequestBody JsonNode body,
            JwtAuthenticationToken auth) {
        Command command;
        try {
            command = Command.parse(body, Action.valueOf(operation.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(CommonError.VALIDATION_FAILED);
        }
        return orders.process(shopId, orderId, command, CurrentActor.id(auth));
    }
}
