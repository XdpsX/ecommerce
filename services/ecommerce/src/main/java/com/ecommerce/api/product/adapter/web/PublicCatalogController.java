package com.ecommerce.api.product.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.product.repository.PublicCatalog;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/public")
public class PublicCatalogController {
    private final PublicCatalog catalog;

    public record Query(
            UUID shopId,
            @Size(max = 160) String q,
            Boolean inStock,
            @Min(0) Integer page) {
        public Query {
            page = page == null ? 0 : page;
            q = q == null ? "" : q.strip();
        }
    }

    @GetMapping("/shops")
    PublicCatalog.Page<PublicCatalog.Shop> shops(@Valid @ModelAttribute Query query) {
        return catalog.shops(query.page());
    }

    @GetMapping("/products")
    ResponseEntity<PublicCatalog.Listing> products(@Valid @ModelAttribute Query query) {
        return ResponseEntity.ofNullable(
                catalog.products(query.shopId(), query.q(), Boolean.TRUE.equals(query.inStock()), query.page()));
    }

    @GetMapping("/shops/{shopId}/products/{productId}")
    ResponseEntity<PublicCatalog.Detail> detail(@PathVariable UUID shopId, @PathVariable UUID productId) {
        return ResponseEntity.ofNullable(catalog.detail(shopId, productId));
    }
}
