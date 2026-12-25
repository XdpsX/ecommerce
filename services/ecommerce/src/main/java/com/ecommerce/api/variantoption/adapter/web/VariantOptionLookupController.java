package com.ecommerce.api.variantoption.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.product.service.ProductOptionsService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupItem;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupQuery;
import com.ecommerce.api.variantoption.application.model.VariantValueLookupItem;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/catalog/variant-options")
public class VariantOptionLookupController {
    private final ProductOptionsService service;

    @GetMapping
    ResponseEntity<PageResponse<VariantOptionLookupItem>> options(
            @PathVariable UUID shopId,
            @Valid @ModelAttribute VariantOptionLookupQuery query,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(PageResponse.from(service.lookupOptions(shopId, CurrentActor.id(auth), query)));
    }

    @GetMapping("/{optionId}/values")
    ResponseEntity<PageResponse<VariantValueLookupItem>> values(
            @PathVariable UUID shopId,
            @PathVariable UUID optionId,
            @Valid @ModelAttribute VariantOptionLookupQuery query,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(PageResponse.from(service.lookupValues(shopId, optionId, CurrentActor.id(auth), query)));
    }
}
