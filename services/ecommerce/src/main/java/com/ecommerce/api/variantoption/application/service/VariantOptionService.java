package com.ecommerce.api.variantoption.application.service;

import java.text.Normalizer;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.variantoption.application.exception.VariantOptionException;
import com.ecommerce.api.variantoption.application.exception.VariantOptionException.Code;
import com.ecommerce.api.variantoption.application.model.VariantOptionPage;
import com.ecommerce.api.variantoption.application.model.VariantOptionView;
import com.ecommerce.api.variantoption.application.port.VariantOptionPersistence;
import com.ecommerce.api.variantoption.application.port.VariantOptionPersistence.Query;
import com.ecommerce.api.variantoption.domain.VariantOptionCodePolicy;

@Service
public class VariantOptionService {
    private static final int MAX_NAME_LENGTH = 100;
    private final VariantOptionPersistence persistence;

    public VariantOptionService(VariantOptionPersistence persistence) {
        this.persistence = persistence;
    }

    @Transactional(readOnly = true)
    public VariantOptionPage list(QueryInput input) {
        if (input.page() < 0 || input.size() < 1 || input.size() > 100) throw invalid("page");
        String term = cleanQuery(input.q());
        String status = input.status() == null ? null : requiredStatus(input.status());
        String sortBy = input.sortBy() == null ? "name" : input.sortBy();
        if (!Set.of("code", "name", "createdAt", "updatedAt").contains(sortBy)) throw invalid("sortBy");
        String direction = input.sortDirection() == null ? "asc" : input.sortDirection();
        if (!Set.of("asc", "desc").contains(direction)) throw invalid("sortDirection");
        return persistence.findPage(new Query(input.page(), input.size(), term, status, sortBy, direction));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VariantOptionView get(UUID id) {
        return persistence.find(id);
    }

    @Transactional
    public VariantOptionView create(Create input, UUID actor) {
        String name = cleanName(input.name());
        String code = explicitCode(input.code(), input.codePresent());
        String status = createStatus(input.status());
        return persistence.createOption(
                UUID.randomUUID(),
                name,
                code,
                code == null ? VariantOptionCodePolicy.candidates(name, true) : List.of(code),
                status,
                actor,
                Instant.now());
    }

    @Transactional
    public VariantOptionView update(UUID id, Update input, UUID actor) {
        if (input.expectedVersion() < 0) throw invalid("expectedVersion");
        return persistence.updateOption(
                id,
                cleanName(input.name()),
                requiredStatus(input.status()),
                input.expectedVersion(),
                actor,
                Instant.now());
    }

    @Transactional
    public VariantOptionView createValue(UUID optionId, CreateValue input, UUID actor) {
        if (input.expectedVersion() < 0) throw invalid("expectedVersion");
        String name = cleanName(input.name());
        String code = explicitCode(input.code(), input.codePresent());
        return persistence.createValue(
                optionId,
                UUID.randomUUID(),
                name,
                code,
                code == null ? VariantOptionCodePolicy.candidates(name, false) : List.of(code),
                createStatus(input.status()),
                input.expectedVersion(),
                actor,
                Instant.now());
    }

    @Transactional
    public VariantOptionView updateValue(UUID optionId, UUID valueId, UpdateValue input, UUID actor) {
        if (input.expectedVersion() < 0) throw invalid("expectedVersion");
        return persistence.updateValue(
                optionId,
                valueId,
                cleanName(input.name()),
                requiredStatus(input.status()),
                input.expectedVersion(),
                actor,
                Instant.now());
    }

    @Transactional
    public VariantOptionView reorder(UUID optionId, Reorder input, UUID actor) {
        if (input.expectedVersion() < 0 || input.orderedIds() == null) throw invalid("orderedIds");
        if (input.orderedIds().stream().anyMatch(java.util.Objects::isNull)) {
            throw invalid("orderedIds");
        }
        List<UUID> ids = List.copyOf(input.orderedIds());
        if (new HashSet<>(ids).size() != ids.size()) throw invalid("orderedIds");
        return persistence.reorder(optionId, ids, input.expectedVersion(), actor, Instant.now());
    }

    private static String cleanName(String value) {
        if (value == null) throw invalid("name");
        String trimmed = value.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (Character.isHighSurrogate(ch)) {
                if (i + 1 >= trimmed.length() || !Character.isLowSurrogate(trimmed.charAt(++i))) throw invalid("name");
            } else if (Character.isLowSurrogate(ch)) {
                throw invalid("name");
            }
        }
        String result = Normalizer.normalize(trimmed, Normalizer.Form.NFC);
        int length = result.codePointCount(0, result.length());
        if (length == 0 || length > MAX_NAME_LENGTH) throw invalid("name");
        return result;
    }

    private static String cleanQuery(String value) {
        if (value == null) return null;
        String result = Normalizer.normalize(value.trim(), Normalizer.Form.NFC);
        if (result.codePointCount(0, result.length()) > 200) throw invalid("q");
        return result.isBlank() ? null : result;
    }

    private static String explicitCode(String code, boolean present) {
        if (!present) return null;
        if (!VariantOptionCodePolicy.valid(code)) throw invalid("code");
        return code;
    }

    private static String createStatus(String value) {
        return requiredStatus(value == null ? "INACTIVE" : value);
    }

    private static String requiredStatus(String value) {
        if (value == null || !Set.of("ACTIVE", "INACTIVE").contains(value)) throw invalid("status");
        return value;
    }

    private static VariantOptionException invalid(String field) {
        return new VariantOptionException(
                Code.VALIDATION_FAILED, "The Variant Option field is invalid: " + field + ".");
    }

    public record Create(String name, String code, boolean codePresent, String status) {}

    public record Update(String name, String status, long expectedVersion) {}

    public record CreateValue(String name, String code, boolean codePresent, String status, long expectedVersion) {}

    public record UpdateValue(String name, String status, long expectedVersion) {}

    public record Reorder(List<UUID> orderedIds, long expectedVersion) {}

    public record QueryInput(int page, int size, String q, String status, String sortBy, String sortDirection) {}
}
