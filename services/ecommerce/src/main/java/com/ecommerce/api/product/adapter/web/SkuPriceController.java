package com.ecommerce.api.product.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.product.dto.SkuPriceRequest;
import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.product.service.SkuPricingService;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/products/{productId}/skus/{skuId}/price")
public class SkuPriceController {
    private final SkuPricingService service;

    @PutMapping
    ResponseEntity<SkuView> update(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @PathVariable UUID skuId,
            @Valid @RequestBody SkuPriceRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.update(shopId, productId, skuId, request, CurrentActor.id(auth)));
    }
}
