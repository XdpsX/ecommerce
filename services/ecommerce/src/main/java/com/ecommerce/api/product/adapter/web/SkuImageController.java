package com.ecommerce.api.product.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import com.ecommerce.api.product.dto.SkuImageRequest;
import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.product.service.ProductGalleryService;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/products/{productId}/skus/{skuId}/image")
public class SkuImageController {
    private final ProductGalleryService service;

    @PutMapping
    ResponseEntity<SkuView> update(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @PathVariable UUID skuId,
            @Valid @RequestBody SkuImageRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.updateSkuImage(shopId, productId, skuId, request, CurrentActor.id(auth)));
    }
}
