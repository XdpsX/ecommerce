package com.ecommerce.api.brand.adapter.web;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.brand.application.model.BrandCreateRequest;
import com.ecommerce.api.brand.application.model.BrandListQuery;
import com.ecommerce.api.brand.application.model.BrandNameQuery;
import com.ecommerce.api.brand.application.model.BrandUpdateRequest;
import com.ecommerce.api.brand.application.model.BrandView;
import com.ecommerce.api.brand.application.service.BrandService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;
import com.ecommerce.api.shared.web.SlugSuggestionResponse;

import lombok.RequiredArgsConstructor;

@RestController
@Validated
@RequestMapping("/api/admin/brands")
@RequiredArgsConstructor
public class BrandController {
    private final BrandService service;

    @GetMapping
    ResponseEntity<PageResponse<BrandView>> list(@Valid @ModelAttribute BrandListQuery query) {
        return ResponseEntity.ok().body(PageResponse.from(service.list(query)));
    }

    @GetMapping("/slug-suggestion")
    ResponseEntity<SlugSuggestionResponse> suggest(@Valid @ModelAttribute BrandNameQuery query) {
        return ResponseEntity.ok().body(new SlugSuggestionResponse(service.suggest(query)));
    }

    @GetMapping("/{id}")
    ResponseEntity<BrandView> get(@PathVariable UUID id) {
        return ResponseEntity.ok().body(service.get(id));
    }

    @PostMapping
    ResponseEntity<BrandView> create(@Valid @RequestBody BrandCreateRequest request, JwtAuthenticationToken auth) {
        BrandView created =
                service.create(request, CurrentActor.id(auth), auth.getToken().getTokenValue());
        return ResponseEntity.created(URI.create("/api/admin/brands/" + created.id()))
                .body(created);
    }

    @PutMapping("/{id}")
    ResponseEntity<BrandView> update(
            @PathVariable UUID id, @Valid @RequestBody BrandUpdateRequest request, JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .body(service.update(
                        id, request, CurrentActor.id(auth), auth.getToken().getTokenValue()));
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable UUID id, @RequestParam @NotNull @PositiveOrZero Long expectedVersion) {
        service.delete(id, expectedVersion);
        return ResponseEntity.noContent().build();
    }
}
