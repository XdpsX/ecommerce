package com.ecommerce.api.shop.adapter.web;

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
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;
import com.ecommerce.api.shop.application.model.ShopActivateRequest;
import com.ecommerce.api.shop.application.model.ShopCreateRequest;
import com.ecommerce.api.shop.application.model.ShopOwnedPageQuery;
import com.ecommerce.api.shop.application.model.ShopRegistryQuery;
import com.ecommerce.api.shop.application.model.ShopUpdateRequest;
import com.ecommerce.api.shop.application.model.ShopView;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class ShopController {
    private final ShopService shops;

    @GetMapping("/api/admin/shops")
    ResponseEntity<PageResponse<ShopView>> registry(@Valid @ModelAttribute ShopRegistryQuery query) {
        var result = shops.registry(query);
        return ResponseEntity.ok().body(PageResponse.from(result));
    }

    @PostMapping("/api/admin/shops")
    ResponseEntity<ShopView> create(
            @Valid @RequestBody ShopCreateRequest request, JwtAuthenticationToken authentication) {
        ShopView created = shops.create(
                request,
                CurrentActor.id(authentication),
                authentication.getToken().getTokenValue());
        return ResponseEntity.created(URI.create("/api/admin/shops/" + created.id()))
                .body(created);
    }

    @GetMapping("/api/admin/shops/{id}")
    ResponseEntity<ShopView> get(@PathVariable UUID id) {
        return ResponseEntity.ok().body(shops.detail(id));
    }

    @PutMapping("/api/admin/shops/{id}")
    ResponseEntity<ShopView> update(
            @PathVariable UUID id,
            @Valid @RequestBody ShopUpdateRequest request,
            JwtAuthenticationToken authentication) {
        return ResponseEntity.ok().body(shops.update(id, request, CurrentActor.id(authentication)));
    }

    @PostMapping("/api/admin/shops/{id}/activate")
    ResponseEntity<ShopView> activate(
            @PathVariable UUID id,
            @Valid @RequestBody ShopActivateRequest request,
            JwtAuthenticationToken authentication) {
        return ResponseEntity.ok()
                .body(shops.activate(
                        id,
                        request,
                        CurrentActor.id(authentication),
                        authentication.getToken().getTokenValue()));
    }

    @GetMapping("/api/shops")
    ResponseEntity<PageResponse<ShopView>> ownedPage(
            JwtAuthenticationToken authentication, @Valid @ModelAttribute ShopOwnedPageQuery query) {
        var result = shops.owned(CurrentActor.id(authentication), query);
        return ResponseEntity.ok().body(PageResponse.from(result));
    }

    @GetMapping("/api/shops/{id}")
    ResponseEntity<ShopView> ownedShop(@PathVariable UUID id, JwtAuthenticationToken authentication) {
        return ResponseEntity.ok().body(shops.ownedDetail(id, CurrentActor.id(authentication)));
    }

    @GetMapping("/api/shops/{id}/access")
    ResponseEntity<Void> checkOwnedAccess(@PathVariable UUID id, JwtAuthenticationToken authentication) {
        shops.checkAccess(id, CurrentActor.id(authentication));
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/api/shops/{id}")
    ResponseEntity<ShopView> updateOwned(
            @PathVariable UUID id,
            @Valid @RequestBody ShopUpdateRequest request,
            JwtAuthenticationToken authentication) {
        return ResponseEntity.ok().body(shops.updateOwned(id, request, CurrentActor.id(authentication)));
    }
}
