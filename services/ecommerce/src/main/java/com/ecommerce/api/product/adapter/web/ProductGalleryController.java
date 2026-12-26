package com.ecommerce.api.product.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

import com.ecommerce.api.product.dto.ProductGalleryRequest;
import com.ecommerce.api.product.dto.ProductGalleryView;
import com.ecommerce.api.product.service.ProductGalleryService;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/products/{productId}/gallery")
public class ProductGalleryController {
    private final ProductGalleryService service;

    @GetMapping
    ResponseEntity<ProductGalleryView> get(
            @PathVariable UUID shopId, @PathVariable UUID productId, JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.get(shopId, productId, CurrentActor.id(auth)));
    }

    @PutMapping
    ResponseEntity<ProductGalleryView> update(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @Valid @RequestBody ProductGalleryRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.update(
                        shopId,
                        productId,
                        request,
                        CurrentActor.id(auth),
                        auth.getToken().getTokenValue()));
    }
}
