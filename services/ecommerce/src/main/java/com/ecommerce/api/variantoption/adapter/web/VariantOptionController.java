package com.ecommerce.api.variantoption.adapter.web;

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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;
import com.ecommerce.api.variantoption.application.model.VariantOptionCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionListQuery;
import com.ecommerce.api.variantoption.application.model.VariantOptionSummary;
import com.ecommerce.api.variantoption.application.model.VariantOptionUpdateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueReorderRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueUpdateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionView;
import com.ecommerce.api.variantoption.application.service.VariantOptionService;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/admin/variant-options")
public class VariantOptionController {
    private final VariantOptionService service;

    @GetMapping
    ResponseEntity<PageResponse<VariantOptionSummary>> list(@Valid @ModelAttribute VariantOptionListQuery query) {
        var result = service.list(query);
        return ResponseEntity.ok().body(PageResponse.from(result));
    }

    @GetMapping("/{optionId}")
    ResponseEntity<VariantOptionView> get(@PathVariable UUID optionId) {
        return ResponseEntity.ok().body(service.get(optionId));
    }

    @PostMapping
    ResponseEntity<VariantOptionView> create(
            @Valid @RequestBody VariantOptionCreateRequest request, JwtAuthenticationToken auth) {
        VariantOptionView created = service.create(request, CurrentActor.id(auth));
        return ResponseEntity.created(URI.create("/api/admin/variant-options/" + created.id()))
                .body(created);
    }

    @PutMapping("/{optionId}")
    ResponseEntity<VariantOptionView> update(
            @PathVariable UUID optionId,
            @Valid @RequestBody VariantOptionUpdateRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(service.update(optionId, request, CurrentActor.id(auth)));
    }

    @PostMapping("/{optionId}/values")
    ResponseEntity<VariantOptionView> addValue(
            @PathVariable UUID optionId,
            @Valid @RequestBody VariantOptionValueCreateRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.status(201).body(service.createValue(optionId, request, CurrentActor.id(auth)));
    }

    @PutMapping("/{optionId}/values/order")
    ResponseEntity<VariantOptionView> reorder(
            @PathVariable UUID optionId,
            @Valid @RequestBody VariantOptionValueReorderRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(service.reorder(optionId, request, CurrentActor.id(auth)));
    }

    @PutMapping("/{optionId}/values/{valueId}")
    ResponseEntity<VariantOptionView> updateValue(
            @PathVariable UUID optionId,
            @PathVariable UUID valueId,
            @Valid @RequestBody VariantOptionValueUpdateRequest request,
            JwtAuthenticationToken auth) {
        return ResponseEntity.ok().body(service.updateValue(optionId, valueId, request, CurrentActor.id(auth)));
    }
}
