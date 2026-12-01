package com.ecommerce.api.brand.adapter.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.brand.application.model.BrandView;
import com.ecommerce.api.brand.application.service.BrandService;
import com.ecommerce.api.brand.application.service.BrandService.Create;
import com.ecommerce.api.brand.application.service.BrandService.Query;
import com.ecommerce.api.brand.application.service.BrandService.Update;

@RestController
@Validated
@RequestMapping("/api/admin/brands")
public class BrandController {
    private final BrandService service;

    public BrandController(BrandService service) {
        this.service = service;
    }

    @GetMapping
    ResponseEntity<BrandPage> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String visibility,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDirection) {
        Page<BrandView> result = service.list(new Query(page, size, q, status, visibility, sortBy, sortDirection));
        return noStore()
                .body(new BrandPage(
                        result.getContent(),
                        result.getTotalElements(),
                        result.getTotalPages(),
                        result.getNumber(),
                        result.getSize()));
    }

    @GetMapping("/slug-suggestion")
    ResponseEntity<SlugSuggestion> suggest(@RequestParam String name) {
        return noStore().body(new SlugSuggestion(service.suggest(name)));
    }

    @GetMapping("/{id}")
    ResponseEntity<BrandView> get(@PathVariable UUID id) {
        return noStore().body(service.get(id));
    }

    @PostMapping
    ResponseEntity<BrandView> create(@Valid @RequestBody CreateRequest request, JwtAuthenticationToken auth) {
        BrandView created = service.create(
                new Create(
                        request.name(),
                        request.slug(),
                        request.description(),
                        request.logoAssetId(),
                        request.status(),
                        request.visibility()),
                actor(auth));
        return ResponseEntity.created(URI.create("/api/admin/brands/" + created.id()))
                .cacheControl(CacheControl.noStore())
                .body(created);
    }

    @PutMapping("/{id}")
    ResponseEntity<BrandView> update(
            @PathVariable UUID id, @Valid @RequestBody UpdateRequest request, JwtAuthenticationToken auth) {
        return noStore()
                .body(service.update(
                        id,
                        new Update(
                                request.name(),
                                request.slug(),
                                request.description(),
                                request.logoAction(),
                                request.logoAssetId(),
                                request.status(),
                                request.visibility(),
                                request.expectedVersion()),
                        actor(auth)));
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable UUID id, @RequestParam @NotNull @PositiveOrZero Long expectedVersion) {
        service.delete(id, expectedVersion);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private static ResponseEntity.BodyBuilder noStore() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore());
    }

    private static UUID actor(JwtAuthenticationToken auth) {
        try {
            return UUID.fromString(auth.getToken().getSubject());
        } catch (IllegalArgumentException exception) {
            throw new org.springframework.security.access.AccessDeniedException("Invalid actor");
        }
    }

    record CreateRequest(
            String name, String slug, String description, UUID logoAssetId, String status, String visibility) {}

    record UpdateRequest(
            String name,
            String slug,
            String description,
            String logoAction,
            UUID logoAssetId,
            String status,
            String visibility,
            @NotNull @PositiveOrZero Long expectedVersion) {}

    record SlugSuggestion(String slug) {}

    public record BrandPage(List<BrandView> content, long totalElements, int totalPages, int number, int size) {}
}
