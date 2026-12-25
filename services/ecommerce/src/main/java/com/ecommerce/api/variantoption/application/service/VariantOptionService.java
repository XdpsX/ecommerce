package com.ecommerce.api.variantoption.application.service;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.variantoption.adapter.persistence.VariantOptionRepository;
import com.ecommerce.api.variantoption.application.model.VariantOptionCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionListQuery;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupItem;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupQuery;
import com.ecommerce.api.variantoption.application.model.VariantOptionSummary;
import com.ecommerce.api.variantoption.application.model.VariantOptionUpdateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueCreateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueReorderRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionValueUpdateRequest;
import com.ecommerce.api.variantoption.application.model.VariantOptionView;
import com.ecommerce.api.variantoption.application.model.VariantSelection;
import com.ecommerce.api.variantoption.application.model.VariantValueLookupItem;
import com.ecommerce.api.variantoption.domain.VariantOptionCodePolicy;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class VariantOptionService {
    private final VariantOptionRepository repository;

    @Transactional(readOnly = true)
    public Page<VariantOptionSummary> list(VariantOptionListQuery input) {
        return repository.findPage(input);
    }

    @Transactional(readOnly = true)
    public Page<VariantOptionLookupItem> lookupOptions(VariantOptionLookupQuery query) {
        return repository.findAssignableOptions(query);
    }

    @Transactional(readOnly = true)
    public Page<VariantValueLookupItem> lookupValues(UUID optionId, VariantOptionLookupQuery query) {
        return repository.findAssignableValues(optionId, query);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockAssignableOptions(List<UUID> optionIds) {
        return repository.lockAssignableOptions(optionIds);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockAssignableSelections(List<VariantSelection> selections) {
        return repository.lockAssignableSelections(selections);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public VariantOptionView get(UUID id) {
        return repository.find(id);
    }

    @Transactional
    public VariantOptionView create(VariantOptionCreateRequest input, UUID actor) {
        String name = input.name();
        String code = input.codePresent() ? input.code() : null;
        return repository.createOption(
                UUID.randomUUID(),
                name,
                code,
                code == null ? VariantOptionCodePolicy.candidates(name, true) : List.of(code),
                input.status().name(),
                actor,
                Instant.now());
    }

    @Transactional
    public VariantOptionView update(UUID id, VariantOptionUpdateRequest input, UUID actor) {
        return repository.updateOption(
                id, input.name(), input.status().name(), input.expectedVersion(), actor, Instant.now());
    }

    @Transactional
    public VariantOptionView createValue(UUID optionId, VariantOptionValueCreateRequest input, UUID actor) {
        long expectedVersion = input.expectedVersion();
        String name = input.name();
        String code = input.codePresent() ? input.code() : null;
        return repository.createValue(
                optionId,
                UUID.randomUUID(),
                name,
                code,
                code == null ? VariantOptionCodePolicy.candidates(name, false) : List.of(code),
                input.status().name(),
                expectedVersion,
                actor,
                Instant.now());
    }

    @Transactional
    public VariantOptionView updateValue(
            UUID optionId, UUID valueId, VariantOptionValueUpdateRequest input, UUID actor) {
        return repository.updateValue(
                optionId, valueId, input.name(), input.status().name(), input.expectedVersion(), actor, Instant.now());
    }

    @Transactional
    public VariantOptionView reorder(UUID optionId, VariantOptionValueReorderRequest input, UUID actor) {
        long expectedVersion = input.expectedVersion();
        List<UUID> ids = List.copyOf(input.orderedIds());
        if (new HashSet<>(ids).size() != ids.size())
            throw new BusinessException(
                    CommonError.VALIDATION_FAILED, "The Variant Option field is invalid: orderedIds.");
        return repository.reorder(optionId, ids, expectedVersion, actor, Instant.now());
    }
}
