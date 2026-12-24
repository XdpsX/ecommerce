package com.ecommerce.api.category.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.category.application.model.CategoryLookupItem;
import com.ecommerce.api.category.application.model.CategoryLookupQuery;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/catalog/categories")
public class CategoryLookupController {
    private final CategoryService service;

    @GetMapping
    ResponseEntity<PageResponse<CategoryLookupItem>> list(
            @PathVariable UUID shopId, @Valid @ModelAttribute CategoryLookupQuery query, JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(PageResponse.from(service.lookup(shopId, CurrentActor.id(auth), query)));
    }
}
