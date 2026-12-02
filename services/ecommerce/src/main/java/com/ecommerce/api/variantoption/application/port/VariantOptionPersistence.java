package com.ecommerce.api.variantoption.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ecommerce.api.variantoption.application.model.VariantOptionPage;
import com.ecommerce.api.variantoption.application.model.VariantOptionView;

public interface VariantOptionPersistence {
    VariantOptionPage findPage(Query query);

    VariantOptionView find(UUID optionId);

    VariantOptionView createOption(
            UUID id, String name, String code, List<String> candidates, String status, UUID actor, Instant now);

    VariantOptionView updateOption(UUID id, String name, String status, long expectedVersion, UUID actor, Instant now);

    VariantOptionView createValue(
            UUID optionId,
            UUID valueId,
            String name,
            String code,
            List<String> candidates,
            String status,
            long expectedVersion,
            UUID actor,
            Instant now);

    VariantOptionView updateValue(
            UUID optionId, UUID valueId, String name, String status, long expectedVersion, UUID actor, Instant now);

    VariantOptionView reorder(UUID optionId, List<UUID> orderedIds, long expectedVersion, UUID actor, Instant now);

    record Query(int page, int size, String term, String status, String sortBy, String sortDirection) {}
}
