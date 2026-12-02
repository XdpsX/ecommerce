package com.ecommerce.api.variantoption.adapter.web;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.variantoption.application.model.VariantOptionPage;
import com.ecommerce.api.variantoption.application.model.VariantOptionView;
import com.ecommerce.api.variantoption.application.service.VariantOptionService;
import com.ecommerce.api.variantoption.application.service.VariantOptionService.Create;
import com.ecommerce.api.variantoption.application.service.VariantOptionService.CreateValue;
import com.ecommerce.api.variantoption.application.service.VariantOptionService.QueryInput;
import com.ecommerce.api.variantoption.application.service.VariantOptionService.Reorder;
import com.ecommerce.api.variantoption.application.service.VariantOptionService.Update;
import com.ecommerce.api.variantoption.application.service.VariantOptionService.UpdateValue;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonSetter;

import tools.jackson.databind.JsonNode;

@RestController
@Validated
@RequestMapping("/api/admin/variant-options")
public class VariantOptionController {
    private final VariantOptionService service;

    public VariantOptionController(VariantOptionService service) {
        this.service = service;
    }

    @GetMapping
    ResponseEntity<VariantOptionPage> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDirection) {
        return noStore().body(service.list(new QueryInput(page, size, q, status, sortBy, sortDirection)));
    }

    @GetMapping("/{optionId}")
    ResponseEntity<VariantOptionView> get(@PathVariable UUID optionId) {
        return noStore().body(service.get(optionId));
    }

    @PostMapping
    ResponseEntity<VariantOptionView> create(@RequestBody CreateRequest request, JwtAuthenticationToken auth) {
        VariantOptionView created = service.create(
                new Create(request.name, request.code, request.codePresent, request.status), actor(auth));
        return ResponseEntity.created(URI.create("/api/admin/variant-options/" + created.id()))
                .cacheControl(CacheControl.noStore())
                .body(created);
    }

    @PutMapping("/{optionId}")
    ResponseEntity<VariantOptionView> update(
            @PathVariable UUID optionId, @RequestBody UpdateRequest request, JwtAuthenticationToken auth) {
        return noStore()
                .body(service.update(
                        optionId,
                        new Update(request.name, request.status, requiredVersion(request.expectedVersion)),
                        actor(auth)));
    }

    @PostMapping("/{optionId}/values")
    ResponseEntity<VariantOptionView> addValue(
            @PathVariable UUID optionId, @RequestBody CreateValueRequest request, JwtAuthenticationToken auth) {
        return ResponseEntity.status(201)
                .cacheControl(CacheControl.noStore())
                .body(service.createValue(
                        optionId,
                        new CreateValue(
                                request.name,
                                request.code,
                                request.codePresent,
                                request.status,
                                requiredVersion(request.expectedVersion)),
                        actor(auth)));
    }

    @PutMapping("/{optionId}/values/order")
    ResponseEntity<VariantOptionView> reorder(
            @PathVariable UUID optionId, @RequestBody ReorderRequest request, JwtAuthenticationToken auth) {
        return noStore()
                .body(service.reorder(
                        optionId,
                        new Reorder(request.orderedIds, requiredVersion(request.expectedVersion)),
                        actor(auth)));
    }

    @PutMapping("/{optionId}/values/{valueId}")
    ResponseEntity<VariantOptionView> updateValue(
            @PathVariable UUID optionId,
            @PathVariable UUID valueId,
            @RequestBody UpdateValueRequest request,
            JwtAuthenticationToken auth) {
        return noStore()
                .body(service.updateValue(
                        optionId,
                        valueId,
                        new UpdateValue(request.name, request.status, requiredVersion(request.expectedVersion)),
                        actor(auth)));
    }

    private static long requiredVersion(Long version) {
        if (version == null || version < 0) {
            throw new com.ecommerce.api.variantoption.application.exception.VariantOptionException(
                    com.ecommerce.api.variantoption.application.exception.VariantOptionException.Code.VALIDATION_FAILED,
                    "The Variant Option expectedVersion is invalid.");
        }
        return version;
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

    public abstract static class StrictRequest {
        @JsonAnySetter
        public void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("Unsupported request field.");
        }
    }

    public static class CreateRequest extends StrictRequest {
        public String name;
        public String status;
        public String code;
        boolean codePresent;

        @JsonSetter("code")
        public void setCode(JsonNode code) {
            codePresent = true;
            if (code == null || code.isNull()) {
                this.code = null;
                return;
            }
            if (!code.isTextual()) {
                throw new IllegalArgumentException("The code field must be a JSON string.");
            }
            this.code = code.textValue();
        }
    }

    public static class UpdateRequest extends StrictRequest {
        public String name;
        public String status;
        public Long expectedVersion;
    }

    public static class CreateValueRequest extends StrictRequest {
        public String name;
        public String status;
        public String code;
        public Long expectedVersion;
        boolean codePresent;

        @JsonSetter("code")
        public void setCode(JsonNode code) {
            codePresent = true;
            if (code == null || code.isNull()) {
                this.code = null;
                return;
            }
            if (!code.isTextual()) {
                throw new IllegalArgumentException("The code field must be a JSON string.");
            }
            this.code = code.textValue();
        }
    }

    public static class UpdateValueRequest extends StrictRequest {
        public String name;
        public String status;
        public Long expectedVersion;
    }

    public static class ReorderRequest extends StrictRequest {
        public List<UUID> orderedIds;
        public Long expectedVersion;
    }
}
