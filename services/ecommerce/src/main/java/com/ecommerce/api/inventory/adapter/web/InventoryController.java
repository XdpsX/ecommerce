package com.ecommerce.api.inventory.adapter.web;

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

import com.ecommerce.api.inventory.dto.InventoryActivity;
import com.ecommerce.api.inventory.dto.InventoryAdjustmentRequest;
import com.ecommerce.api.inventory.dto.InventoryAdjustmentView;
import com.ecommerce.api.inventory.dto.InventoryHistoryQuery;
import com.ecommerce.api.inventory.dto.InventoryItem;
import com.ecommerce.api.inventory.dto.InventoryListQuery;
import com.ecommerce.api.inventory.service.InventoryService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/inventory")
public class InventoryController {
    private final InventoryService inventory;

    @GetMapping
    PageResponse<InventoryItem> list(
            @PathVariable UUID shopId, @Valid @ModelAttribute InventoryListQuery query, JwtAuthenticationToken auth) {
        return PageResponse.from(inventory.list(shopId, query, CurrentActor.id(auth)));
    }

    @GetMapping("/{skuId}")
    InventoryItem detail(@PathVariable UUID shopId, @PathVariable UUID skuId, JwtAuthenticationToken auth) {
        return inventory.detail(shopId, skuId, CurrentActor.id(auth));
    }

    @GetMapping("/{skuId}/activity")
    PageResponse<InventoryActivity> activity(
            @PathVariable UUID shopId,
            @PathVariable UUID skuId,
            @Valid @ModelAttribute InventoryHistoryQuery query,
            JwtAuthenticationToken auth) {
        return PageResponse.from(inventory.activity(shopId, skuId, query, CurrentActor.id(auth)));
    }

    @GetMapping("/{skuId}/adjustments")
    PageResponse<InventoryAdjustmentView> history(
            @PathVariable UUID shopId,
            @PathVariable UUID skuId,
            @Valid @ModelAttribute InventoryHistoryQuery query,
            JwtAuthenticationToken auth) {
        return PageResponse.from(inventory.history(shopId, skuId, query, CurrentActor.id(auth)));
    }

    @GetMapping("/adjustments/{adjustmentId}")
    InventoryAdjustmentView receipt(
            @PathVariable UUID shopId, @PathVariable UUID adjustmentId, JwtAuthenticationToken auth) {
        return inventory.receipt(shopId, adjustmentId, CurrentActor.id(auth));
    }

    @PostMapping("/{skuId}/adjustments")
    InventoryAdjustmentView adjust(
            @PathVariable UUID shopId,
            @PathVariable UUID skuId,
            @Valid @RequestBody InventoryAdjustmentRequest request,
            JwtAuthenticationToken auth) {
        return inventory.adjust(shopId, skuId, request, CurrentActor.id(auth));
    }
}
