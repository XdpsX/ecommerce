package com.ecommerce.api.product.adapter.web;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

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

import com.ecommerce.api.product.dto.ProductCreateRequest;
import com.ecommerce.api.product.dto.ProductListQuery;
import com.ecommerce.api.product.dto.ProductNameQuery;
import com.ecommerce.api.product.dto.ProductSummary;
import com.ecommerce.api.product.dto.ProductUpdateRequest;
import com.ecommerce.api.product.dto.ProductView;
import com.ecommerce.api.product.service.ProductService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;
import com.ecommerce.api.shared.web.SlugSuggestionResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/products")
public class ProductController {
    private final ProductService products;

    @GetMapping
    ResponseEntity<PageResponse<ProductSummary>> list(
            @PathVariable UUID shopId, @Valid @ModelAttribute ProductListQuery query, JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(PageResponse.from(products.list(shopId, query, CurrentActor.id(auth))));
    }

    @PostMapping
    ResponseEntity<ProductView> create(
            @PathVariable UUID shopId, @Valid @RequestBody ProductCreateRequest request, JwtAuthenticationToken auth) {
        ProductView created = products.create(shopId, request, CurrentActor.id(auth));
        return ResponseEntity.created(URI.create("/api/shops/" + shopId + "/products/" + created.id()))
                .body(created);
    }

    @GetMapping("/slug-suggestion")
    ResponseEntity<SlugSuggestionResponse> suggestSlug(
            @PathVariable UUID shopId, @Valid @ModelAttribute ProductNameQuery query, JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .body(new SlugSuggestionResponse(products.suggest(shopId, query, CurrentActor.id(auth))));
    }

    @GetMapping("/{productId}")
    ResponseEntity<ProductView> get(
            @PathVariable UUID shopId, @PathVariable UUID productId, JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(products.get(shopId, productId, CurrentActor.id(auth)));
    }

    @PutMapping("/{productId}")
    ResponseEntity<ProductView> update(
            @PathVariable UUID shopId,
            @PathVariable UUID productId,
            @Valid @RequestBody ProductUpdateRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(products.update(shopId, productId, request, CurrentActor.id(auth)));
    }
}
