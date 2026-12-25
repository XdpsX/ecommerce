package com.ecommerce.api.product.adapter.web;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.product.dto.SkuBatchCreateRequest;
import com.ecommerce.api.product.dto.SkuBatchResult;
import com.ecommerce.api.product.dto.SkuCombinationLookupRequest;
import com.ecommerce.api.product.dto.SkuListQuery;
import com.ecommerce.api.product.dto.SkuPage;
import com.ecommerce.api.product.dto.SkuUpdateRequest;
import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.product.service.SkuService;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/products/{productId}/skus")
public class SkuController {
    private final SkuService service;

    @GetMapping
    ResponseEntity<SkuPage> list(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @Valid @ModelAttribute SkuListQuery query,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.list(shopId, productId, query, CurrentActor.id(auth)));
    }

    @PostMapping("/batch")
    ResponseEntity<SkuBatchResult> create(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @Valid @RequestBody SkuBatchCreateRequest request,
            JwtAuthenticationToken auth) {
        SkuBatchResult result = service.createBatch(shopId, productId, request, CurrentActor.id(auth));
        return ResponseEntity.created(URI.create("/api/shops/" + shopId + "/products/" + productId + "/skus"))
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @PostMapping("/combinations/lookup")
    ResponseEntity<java.util.List<SkuView>> findCombinations(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @Valid @RequestBody SkuCombinationLookupRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.findCombinations(shopId, productId, request, CurrentActor.id(auth)));
    }

    @GetMapping("/{skuId}")
    ResponseEntity<SkuView> get(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @PathVariable UUID skuId,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.get(shopId, productId, skuId, CurrentActor.id(auth)));
    }

    @PutMapping("/{skuId}")
    ResponseEntity<SkuView> update(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @PathVariable UUID skuId,
            @Valid @RequestBody SkuUpdateRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.update(shopId, productId, skuId, request, CurrentActor.id(auth)));
    }
}
