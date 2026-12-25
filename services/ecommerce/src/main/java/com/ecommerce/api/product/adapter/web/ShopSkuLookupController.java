package com.ecommerce.api.product.adapter.web;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.product.service.SkuService;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}/skus/by-code")
public class ShopSkuLookupController {
    private final SkuService service;

    @GetMapping
    ResponseEntity<List<SkuView>> find(
            @org.springframework.web.bind.annotation.PathVariable UUID shopId,
            @RequestParam @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$") String code,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.findShopCode(shopId, code.trim().toUpperCase(Locale.ROOT), CurrentActor.id(auth)));
    }
}
