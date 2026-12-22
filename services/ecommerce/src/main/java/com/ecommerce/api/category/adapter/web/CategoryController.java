package com.ecommerce.api.category.adapter.web;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.category.application.model.CategoryCreateRequest;
import com.ecommerce.api.category.application.model.CategoryDeleteRequest;
import com.ecommerce.api.category.application.model.CategoryListQuery;
import com.ecommerce.api.category.application.model.CategoryMoveRequest;
import com.ecommerce.api.category.application.model.CategoryNameQuery;
import com.ecommerce.api.category.application.model.CategoryParentCandidate;
import com.ecommerce.api.category.application.model.CategoryParentCandidateQuery;
import com.ecommerce.api.category.application.model.CategoryReorderRequest;
import com.ecommerce.api.category.application.model.CategorySnapshot;
import com.ecommerce.api.category.application.model.CategoryStructureBatchRequest;
import com.ecommerce.api.category.application.model.CategoryStructureResult;
import com.ecommerce.api.category.application.model.CategoryUpdateRequest;
import com.ecommerce.api.category.application.model.CategoryView;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;
import com.ecommerce.api.shared.web.SlugSuggestionResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/categories")
public class CategoryController {
    private final CategoryService service;

    @PostMapping
    ResponseEntity<CategoryView> create(
            @Valid @RequestBody CategoryCreateRequest request, JwtAuthenticationToken auth) {
        CategoryView result =
                service.create(request, CurrentActor.id(auth), auth.getToken().getTokenValue());
        return ResponseEntity.created(URI.create("/api/admin/categories/" + result.id()))
                .body(result);
    }

    @GetMapping
    ResponseEntity<PageResponse<CategoryView>> list(@Valid @ModelAttribute CategoryListQuery query) {
        var result = service.list(query);
        return ResponseEntity.ok().body(PageResponse.from(result));
    }

    @GetMapping("/structure")
    ResponseEntity<CategorySnapshot> structure() {
        return ResponseEntity.ok().body(service.snapshot());
    }

    @PutMapping("/structure")
    ResponseEntity<CategorySnapshot> saveStructure(
            @Valid @RequestBody CategoryStructureBatchRequest request, JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(service.saveStructure(request, CurrentActor.id(auth)));
    }

    @GetMapping("/slug-suggestion")
    ResponseEntity<SlugSuggestionResponse> slugSuggestion(@Valid @ModelAttribute CategoryNameQuery query) {
        return ResponseEntity.ok().body(new SlugSuggestionResponse(service.suggest(query)));
    }

    @GetMapping("/parent-candidates")
    ResponseEntity<PageResponse<CategoryParentCandidate>> parentCandidates(
            @Valid @ModelAttribute CategoryParentCandidateQuery query) {
        return ResponseEntity.ok().body(PageResponse.from(service.parentCandidates(query)));
    }

    @GetMapping("/{id}")
    ResponseEntity<CategoryView> get(@PathVariable UUID id) {
        return ResponseEntity.ok().body(service.get(id));
    }

    @PutMapping("/{id}")
    ResponseEntity<CategoryView> update(
            @PathVariable UUID id, @Valid @RequestBody CategoryUpdateRequest request, JwtAuthenticationToken auth) {
        return ResponseEntity.ok()
                .body(service.update(
                        id, request, CurrentActor.id(auth), auth.getToken().getTokenValue()));
    }

    @PostMapping("/{id}/move")
    ResponseEntity<CategoryStructureResult> move(
            @PathVariable UUID id, @Valid @RequestBody CategoryMoveRequest request, JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(service.move(id, request, CurrentActor.id(auth)));
    }

    @PutMapping("/sibling-order")
    ResponseEntity<CategoryStructureResult> reorder(
            @Valid @RequestBody CategoryReorderRequest request, JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(service.reorder(request, CurrentActor.id(auth)));
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(
            @PathVariable UUID id, @Valid @ModelAttribute CategoryDeleteRequest request, JwtAuthenticationToken auth) {
        service.delete(id, request, CurrentActor.id(auth));
        return ResponseEntity.noContent().build();
    }
}
