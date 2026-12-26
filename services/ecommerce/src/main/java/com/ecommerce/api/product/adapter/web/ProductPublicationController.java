package com.ecommerce.api.product.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.product.dto.ProductPublicationRequest;
import com.ecommerce.api.product.dto.ProductPublicationView;
import com.ecommerce.api.product.service.ProductPublicationService;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/products/{productId}/publication")
public class ProductPublicationController {
    private final ProductPublicationService publications;

    @GetMapping
    ResponseEntity<ProductPublicationView> get(
            @PathVariable UUID shopId, @PathVariable UUID productId, JwtAuthenticationToken auth) {
        return ResponseEntity.ok(publications.get(shopId, productId, CurrentActor.id(auth)));
    }

    @PutMapping
    ResponseEntity<ProductPublicationView> update(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @Valid @RequestBody ProductPublicationRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok(publications.update(shopId, productId, request, CurrentActor.id(auth)));
    }
}
