package com.ecommerce.api.shop.adapter.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.shop.application.model.ShopPage;
import com.ecommerce.api.shop.application.model.ShopView;
import com.ecommerce.api.shop.application.service.ShopService;
import com.fasterxml.jackson.annotation.JsonAnySetter;

import tools.jackson.databind.JsonNode;

@RestController
@Validated
public class ShopController {
    private final ShopService shops;

    public ShopController(ShopService shops) {
        this.shops = shops;
    }

    @GetMapping("/api/admin/shops")
    ResponseEntity<ShopPage> registry(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String visibility,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDirection) {
        return noStore().body(shops.registry(page, size, q, status, visibility, sortBy, sortDirection));
    }

    @PostMapping("/api/admin/shops")
    ResponseEntity<ShopView> create(@Valid @RequestBody CreateRequest request, JwtAuthenticationToken authentication) {
        ShopView created = shops.create(
                new ShopService.Create(
                        request.ownerId, request.name, request.slug, request.description, request.currency),
                actor(authentication),
                authentication.getToken().getTokenValue());
        return ResponseEntity.created(URI.create("/api/admin/shops/" + created.id()))
                .cacheControl(CacheControl.noStore())
                .body(created);
    }

    @GetMapping("/api/admin/shops/{id}")
    ResponseEntity<ShopView> get(@PathVariable UUID id) {
        return noStore().body(shops.detail(id));
    }

    @PutMapping("/api/admin/shops/{id}")
    ResponseEntity<ShopView> update(
            @PathVariable UUID id, @Valid @RequestBody UpdateRequest request, JwtAuthenticationToken authentication) {
        return noStore()
                .body(shops.update(
                        id,
                        new ShopService.Update(
                                request.name,
                                request.slug,
                                request.description,
                                request.visibility,
                                request.expectedVersion),
                        actor(authentication)));
    }

    @PostMapping("/api/admin/shops/{id}/activate")
    ResponseEntity<ShopView> activate(
            @PathVariable UUID id, @Valid @RequestBody ActivateRequest request, JwtAuthenticationToken authentication) {
        return noStore()
                .body(shops.activate(
                        id,
                        request.expectedVersion,
                        actor(authentication),
                        authentication.getToken().getTokenValue()));
    }

    @GetMapping("/api/shops")
    ResponseEntity<ShopPage> ownedPage(
            JwtAuthenticationToken authentication,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return noStore().body(shops.owned(actor(authentication), page, size));
    }

    @GetMapping("/api/shops/{id}")
    ResponseEntity<ShopView> ownedShop(@PathVariable UUID id, JwtAuthenticationToken authentication) {
        return noStore().body(shops.ownedDetail(id, actor(authentication)));
    }

    @GetMapping("/api/shops/{id}/access")
    ResponseEntity<Void> checkOwnedAccess(@PathVariable UUID id, JwtAuthenticationToken authentication) {
        shops.checkAccess(id, actor(authentication));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static ResponseEntity.BodyBuilder noStore() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore());
    }

    private static UUID actor(JwtAuthenticationToken authentication) {
        try {
            return UUID.fromString(authentication.getToken().getSubject());
        } catch (IllegalArgumentException invalid) {
            throw new org.springframework.security.access.AccessDeniedException("Invalid actor");
        }
    }

    public static final class CreateRequest {
        @NotNull
        public UUID ownerId;

        @NotBlank
        public String name;

        @NotBlank
        public String slug;

        public String description;
        public String currency;

        @JsonAnySetter
        public void rejectUnknown(String name, JsonNode ignored) {
            throw new IllegalArgumentException("Unsupported Shop field.");
        }
    }

    public static final class UpdateRequest {
        @NotBlank
        public String name;

        @NotBlank
        public String slug;

        public String description;

        @NotBlank
        public String visibility;

        @NotNull
        @PositiveOrZero
        public Long expectedVersion;

        @JsonAnySetter
        public void rejectUnknown(String name, JsonNode ignored) {
            throw new IllegalArgumentException("Unsupported Shop field.");
        }
    }

    public static final class ActivateRequest {
        @NotNull
        @PositiveOrZero
        public Long expectedVersion;

        @JsonAnySetter
        public void rejectUnknown(String name, JsonNode ignored) {
            throw new IllegalArgumentException("Unsupported Shop field.");
        }
    }

    public record Page(List<ShopView> content, long totalElements, int totalPages, int number, int size) {}
}
