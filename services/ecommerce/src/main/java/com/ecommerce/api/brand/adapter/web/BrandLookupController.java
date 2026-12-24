package com.ecommerce.api.brand.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.brand.application.model.BrandLookupItem;
import com.ecommerce.api.brand.application.model.BrandLookupQuery;
import com.ecommerce.api.brand.application.service.BrandService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/catalog/brands")
public class BrandLookupController {
    private final BrandService service;

    @GetMapping
    ResponseEntity<PageResponse<BrandLookupItem>> list(
            @PathVariable UUID shopId, @Valid @ModelAttribute BrandLookupQuery query, JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(PageResponse.from(service.lookup(shopId, CurrentActor.id(auth), query)));
    }
}
