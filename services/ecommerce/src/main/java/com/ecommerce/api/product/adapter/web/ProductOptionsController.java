package com.ecommerce.api.product.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.product.dto.ProductOptionsRequest;
import com.ecommerce.api.product.dto.ProductOptionsView;
import com.ecommerce.api.product.service.ProductOptionsService;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/products/{productId}/options")
public class ProductOptionsController {
    private final ProductOptionsService service;

    @GetMapping
    ResponseEntity<ProductOptionsView> get(
            @PathVariable UUID shopId, @PathVariable UUID productId, JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.get(shopId, productId, CurrentActor.id(auth)));
    }

    @PutMapping
    ResponseEntity<ProductOptionsView> update(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @Valid @RequestBody ProductOptionsRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.update(shopId, productId, request, CurrentActor.id(auth)));
    }
}
