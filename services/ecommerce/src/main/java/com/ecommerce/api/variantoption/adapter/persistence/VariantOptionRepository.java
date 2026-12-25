package com.ecommerce.api.variantoption.adapter.persistence;

import static com.ecommerce.api.generated.jooq.tables.VariantOptionValues.VARIANT_OPTION_VALUES;
import static com.ecommerce.api.generated.jooq.tables.VariantOptions.VARIANT_OPTIONS;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.variantoption.application.exception.VariantOptionError;
import com.ecommerce.api.variantoption.application.model.VariantOptionListQuery;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupItem;
import com.ecommerce.api.variantoption.application.model.VariantOptionLookupQuery;
import com.ecommerce.api.variantoption.application.model.VariantOptionSummary;
import com.ecommerce.api.variantoption.application.model.VariantOptionView;
import com.ecommerce.api.variantoption.application.model.VariantOptionView.Value;
import com.ecommerce.api.variantoption.application.model.VariantSelection;
import com.ecommerce.api.variantoption.application.model.VariantValueLookupItem;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class VariantOptionRepository {
    private final DSLContext dsl;

    public Page<VariantOptionLookupItem> findAssignableOptions(VariantOptionLookupQuery query) {
        Condition where = VARIANT_OPTIONS.STATUS.eq("ACTIVE");
        if (query.q() != null) {
            where = where.and(DSL.condition(
                    "position(lower({0}) IN lower({1})) > 0 OR position(lower({0}) IN lower({2})) > 0",
                    DSL.val(query.q()), VARIANT_OPTIONS.NAME, VARIANT_OPTIONS.CODE));
        }
        var pageable = PageRequest.of(query.page(), query.size());
        long total = dsl.selectCount().from(VARIANT_OPTIONS).where(where).fetchOne(0, Long.class);
        if (pageable.getOffset() > Integer.MAX_VALUE || pageable.getOffset() >= total)
            return new PageImpl<>(List.of(), pageable, total);
        List<VariantOptionLookupItem> content = dsl.selectFrom(VARIANT_OPTIONS)
                .where(where)
                .orderBy(VARIANT_OPTIONS.NAME.collate("C"), VARIANT_OPTIONS.ID)
                .limit(query.size())
                .offset((int) pageable.getOffset())
                .fetch(row -> new VariantOptionLookupItem(
                        row.get(VARIANT_OPTIONS.ID), row.get(VARIANT_OPTIONS.CODE), row.get(VARIANT_OPTIONS.NAME)));
        return new PageImpl<>(content, pageable, total);
    }

    public Page<VariantValueLookupItem> findAssignableValues(UUID optionId, VariantOptionLookupQuery query) {
        Condition where = VARIANT_OPTIONS
                .ID
                .eq(optionId)
                .and(VARIANT_OPTIONS.STATUS.eq("ACTIVE"))
                .and(VARIANT_OPTION_VALUES.STATUS.eq("ACTIVE"));
        if (query.q() != null) {
            where = where.and(DSL.condition(
                    "position(lower({0}) IN lower({1})) > 0 OR position(lower({0}) IN lower({2})) > 0",
                    DSL.val(query.q()), VARIANT_OPTION_VALUES.NAME, VARIANT_OPTION_VALUES.CODE));
        }
        var pageable = PageRequest.of(query.page(), query.size());
        var from =
                VARIANT_OPTION_VALUES.join(VARIANT_OPTIONS).on(VARIANT_OPTION_VALUES.OPTION_ID.eq(VARIANT_OPTIONS.ID));
        long total = dsl.selectCount().from(from).where(where).fetchOne(0, Long.class);
        if (pageable.getOffset() > Integer.MAX_VALUE || pageable.getOffset() >= total)
            return new PageImpl<>(List.of(), pageable, total);
        List<VariantValueLookupItem> content = dsl.select(
                        VARIANT_OPTION_VALUES.ID, VARIANT_OPTION_VALUES.CODE, VARIANT_OPTION_VALUES.NAME)
                .from(VARIANT_OPTION_VALUES)
                .join(VARIANT_OPTIONS)
                .on(VARIANT_OPTION_VALUES.OPTION_ID.eq(VARIANT_OPTIONS.ID))
                .where(where)
                .orderBy(VARIANT_OPTION_VALUES.POSITION, VARIANT_OPTION_VALUES.ID)
                .limit(query.size())
                .offset((int) pageable.getOffset())
                .fetch(row -> new VariantValueLookupItem(
                        row.get(VARIANT_OPTION_VALUES.ID),
                        row.get(VARIANT_OPTION_VALUES.CODE),
                        row.get(VARIANT_OPTION_VALUES.NAME)));
        return new PageImpl<>(content, pageable, total);
    }

    public boolean lockAssignableOptions(List<UUID> optionIds) {
        if (optionIds.isEmpty()) return true;
        List<UUID> ids = optionIds.stream().distinct().sorted().toList();
        if (ids.size() != optionIds.size()) return false;
        var options = dsl.select(VARIANT_OPTIONS.ID, VARIANT_OPTIONS.STATUS)
                .from(VARIANT_OPTIONS)
                .where(VARIANT_OPTIONS.ID.in(ids))
                .orderBy(VARIANT_OPTIONS.ID)
                .forShare()
                .fetch();
        return options.size() == ids.size() && options.stream().allMatch(row -> "ACTIVE".equals(row.value2()));
    }

    public boolean lockAssignableSelections(List<VariantSelection> selections) {
        if (selections.isEmpty()) return true;
        List<UUID> optionIds =
                selections.stream().map(VariantSelection::optionId).distinct().toList();
        if (!lockAssignableOptions(optionIds)) return false;
        var requested = new HashSet<>(selections);
        if (requested.size() != selections.size()) return false;
        var rows = dsl.select(VARIANT_OPTION_VALUES.OPTION_ID, VARIANT_OPTION_VALUES.ID)
                .from(VARIANT_OPTION_VALUES)
                .where(VARIANT_OPTION_VALUES
                        .OPTION_ID
                        .in(optionIds)
                        .and(VARIANT_OPTION_VALUES.ID.in(selections.stream()
                                .map(VariantSelection::valueId)
                                .toList()))
                        .and(VARIANT_OPTION_VALUES.STATUS.eq("ACTIVE")))
                .fetch(row -> new VariantSelection(row.value1(), row.value2()));
        return rows.size() == requested.size() && requested.equals(new HashSet<>(rows));
    }

    public Page<VariantOptionSummary> findPage(VariantOptionListQuery query) {
        Condition where = DSL.trueCondition();
        if (query.q() != null) {
            Field<String> foldedTerm = DSL.field(
                    "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC)",
                    String.class, DSL.val(query.q()));
            Field<String> foldedName = DSL.field(
                    "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC)",
                    String.class, VARIANT_OPTIONS.NAME);
            where = where.and(DSL.condition("position({0} IN {1}) > 0", foldedTerm, foldedName)
                    .or(DSL.condition(
                            "position(lower({0}) IN lower({1})) > 0", DSL.val(query.q()), VARIANT_OPTIONS.CODE)));
        }
        if (query.status() != null)
            where = where.and(VARIANT_OPTIONS.STATUS.eq(query.status().name()));
        long total = dsl.selectCount().from(VARIANT_OPTIONS).where(where).fetchOne(0, Long.class);
        long offset = (long) query.page() * query.size();
        if (offset > Integer.MAX_VALUE || offset >= total) {
            return new PageImpl<>(List.of(), PageRequest.of(query.page(), query.size()), total);
        }
        Field<String> nameOrder = DSL.field(
                "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC) COLLATE \"C\"",
                String.class, VARIANT_OPTIONS.NAME);
        Field<?> order = switch (query.sortBy()) {
            case "code" -> VARIANT_OPTIONS.CODE.collate("C");
            case "name" -> nameOrder;
            case "createdAt" -> VARIANT_OPTIONS.CREATED_AT;
            case "updatedAt" -> VARIANT_OPTIONS.UPDATED_AT;
            default -> throw new IllegalArgumentException("Unsupported Variant Option sort field.");
        };
        var ordered = "asc".equals(query.sortDirection()) ? order.asc() : order.desc();
        List<VariantOptionSummary> content = dsl.selectFrom(VARIANT_OPTIONS)
                .where(where)
                .orderBy(ordered, VARIANT_OPTIONS.ID.asc())
                .limit(query.size())
                .offset((int) offset)
                .fetch(row -> new VariantOptionSummary(
                        row.get(VARIANT_OPTIONS.ID),
                        row.get(VARIANT_OPTIONS.CODE),
                        row.get(VARIANT_OPTIONS.NAME),
                        row.get(VARIANT_OPTIONS.STATUS),
                        row.get(VARIANT_OPTIONS.VERSION),
                        instant(row.get(VARIANT_OPTIONS.CREATED_AT)),
                        row.get(VARIANT_OPTIONS.CREATED_BY),
                        instant(row.get(VARIANT_OPTIONS.UPDATED_AT)),
                        row.get(VARIANT_OPTIONS.UPDATED_BY)));
        return new PageImpl<>(content, PageRequest.of(query.page(), query.size()), total);
    }

    public VariantOptionView find(UUID optionId) {
        var row = dsl.selectFrom(VARIANT_OPTIONS)
                .where(VARIANT_OPTIONS.ID.eq(optionId))
                .fetchOptional()
                .orElseThrow(VariantOptionRepository::optionNotFound);
        List<Value> values = dsl.selectFrom(VARIANT_OPTION_VALUES)
                .where(VARIANT_OPTION_VALUES.OPTION_ID.eq(optionId))
                .orderBy(VARIANT_OPTION_VALUES.POSITION, VARIANT_OPTION_VALUES.ID)
                .fetch(value -> new Value(
                        value.get(VARIANT_OPTION_VALUES.ID),
                        value.get(VARIANT_OPTION_VALUES.CODE),
                        value.get(VARIANT_OPTION_VALUES.NAME),
                        value.get(VARIANT_OPTION_VALUES.STATUS),
                        value.get(VARIANT_OPTION_VALUES.POSITION),
                        instant(value.get(VARIANT_OPTION_VALUES.CREATED_AT)),
                        value.get(VARIANT_OPTION_VALUES.CREATED_BY),
                        instant(value.get(VARIANT_OPTION_VALUES.UPDATED_AT)),
                        value.get(VARIANT_OPTION_VALUES.UPDATED_BY)));
        return new VariantOptionView(
                row.get(VARIANT_OPTIONS.ID),
                row.get(VARIANT_OPTIONS.CODE),
                row.get(VARIANT_OPTIONS.NAME),
                row.get(VARIANT_OPTIONS.STATUS),
                row.get(VARIANT_OPTIONS.VERSION),
                instant(row.get(VARIANT_OPTIONS.CREATED_AT)),
                row.get(VARIANT_OPTIONS.CREATED_BY),
                instant(row.get(VARIANT_OPTIONS.UPDATED_AT)),
                row.get(VARIANT_OPTIONS.UPDATED_BY),
                values);
    }

    public VariantOptionView createOption(
            UUID id, String name, String code, List<String> candidates, String status, UUID actor, Instant now) {
        for (String candidate : candidates) {
            int inserted = dsl.insertInto(VARIANT_OPTIONS)
                    .set(VARIANT_OPTIONS.ID, id)
                    .set(VARIANT_OPTIONS.CODE, candidate)
                    .set(VARIANT_OPTIONS.NAME, name)
                    .set(VARIANT_OPTIONS.STATUS, status)
                    .set(VARIANT_OPTIONS.VERSION, 0L)
                    .set(VARIANT_OPTIONS.CREATED_AT, timestamp(now))
                    .set(VARIANT_OPTIONS.CREATED_BY, actor)
                    .set(VARIANT_OPTIONS.UPDATED_AT, timestamp(now))
                    .set(VARIANT_OPTIONS.UPDATED_BY, actor)
                    .onConflict(VARIANT_OPTIONS.CODE)
                    .doNothing()
                    .execute();
            if (inserted == 1) return find(id);
        }
        throw new BusinessException(
                VariantOptionError.VARIANT_OPTION_CODE_CONFLICT,
                code == null
                        ? "No available code could be generated. Supply an explicit code."
                        : "The Variant Option code is already in use.");
    }

    public VariantOptionView updateOption(
            UUID id, String name, String status, long expectedVersion, UUID actor, Instant now) {
        advance(id, expectedVersion, actor, now);
        dsl.update(VARIANT_OPTIONS)
                .set(VARIANT_OPTIONS.NAME, name)
                .set(VARIANT_OPTIONS.STATUS, status)
                .where(VARIANT_OPTIONS.ID.eq(id))
                .execute();
        return find(id);
    }

    public VariantOptionView createValue(
            UUID optionId,
            UUID valueId,
            String name,
            String code,
            List<String> candidates,
            String status,
            long expectedVersion,
            UUID actor,
            Instant now) {
        advance(optionId, expectedVersion, actor, now);
        int position = dsl.select(
                        DSL.coalesce(DSL.max(VARIANT_OPTION_VALUES.POSITION).plus(1), 0))
                .from(VARIANT_OPTION_VALUES)
                .where(VARIANT_OPTION_VALUES.OPTION_ID.eq(optionId))
                .fetchOne(0, Integer.class);
        for (String candidate : candidates) {
            int inserted = dsl.insertInto(VARIANT_OPTION_VALUES)
                    .set(VARIANT_OPTION_VALUES.ID, valueId)
                    .set(VARIANT_OPTION_VALUES.OPTION_ID, optionId)
                    .set(VARIANT_OPTION_VALUES.CODE, candidate)
                    .set(VARIANT_OPTION_VALUES.NAME, name)
                    .set(VARIANT_OPTION_VALUES.STATUS, status)
                    .set(VARIANT_OPTION_VALUES.POSITION, position)
                    .set(VARIANT_OPTION_VALUES.CREATED_AT, timestamp(now))
                    .set(VARIANT_OPTION_VALUES.CREATED_BY, actor)
                    .set(VARIANT_OPTION_VALUES.UPDATED_AT, timestamp(now))
                    .set(VARIANT_OPTION_VALUES.UPDATED_BY, actor)
                    .onConflict(VARIANT_OPTION_VALUES.OPTION_ID, VARIANT_OPTION_VALUES.CODE)
                    .doNothing()
                    .execute();
            if (inserted == 1) return find(optionId);
        }
        throw new BusinessException(
                VariantOptionError.VARIANT_VALUE_CODE_CONFLICT,
                code == null
                        ? "No available value code could be generated. Supply an explicit code."
                        : "The Variant Option value code is already in use.");
    }

    public VariantOptionView updateValue(
            UUID optionId, UUID valueId, String name, String status, long expectedVersion, UUID actor, Instant now) {
        advance(optionId, expectedVersion, actor, now);
        var current = dsl.selectFrom(VARIANT_OPTION_VALUES)
                .where(VARIANT_OPTION_VALUES.ID.eq(valueId).and(VARIANT_OPTION_VALUES.OPTION_ID.eq(optionId)))
                .fetchOptional()
                .orElseThrow(() -> new BusinessException(
                        VariantOptionError.VARIANT_VALUE_NOT_FOUND, "The Variant Option value does not exist."));
        if (!current.get(VARIANT_OPTION_VALUES.NAME).equals(name)
                || !current.get(VARIANT_OPTION_VALUES.STATUS).equals(status)) {
            dsl.update(VARIANT_OPTION_VALUES)
                    .set(VARIANT_OPTION_VALUES.NAME, name)
                    .set(VARIANT_OPTION_VALUES.STATUS, status)
                    .set(VARIANT_OPTION_VALUES.UPDATED_AT, timestamp(now))
                    .set(VARIANT_OPTION_VALUES.UPDATED_BY, actor)
                    .where(VARIANT_OPTION_VALUES.ID.eq(valueId).and(VARIANT_OPTION_VALUES.OPTION_ID.eq(optionId)))
                    .execute();
        }
        return find(optionId);
    }

    public VariantOptionView reorder(
            UUID optionId, List<UUID> orderedIds, long expectedVersion, UUID actor, Instant now) {
        advance(optionId, expectedVersion, actor, now);
        List<UUID> currentIds = dsl.select(VARIANT_OPTION_VALUES.ID)
                .from(VARIANT_OPTION_VALUES)
                .where(VARIANT_OPTION_VALUES.OPTION_ID.eq(optionId))
                .orderBy(VARIANT_OPTION_VALUES.POSITION, VARIANT_OPTION_VALUES.ID)
                .fetch(VARIANT_OPTION_VALUES.ID);
        if (currentIds.size() != orderedIds.size() || !new HashSet<>(currentIds).equals(new HashSet<>(orderedIds))) {
            throw new BusinessException(
                    CommonError.VALIDATION_FAILED, "The ordered value IDs must contain every value exactly once.");
        }
        dsl.execute("SET CONSTRAINTS variant_option_values_position_unique DEFERRED");
        for (int i = 0; i < orderedIds.size(); i++) {
            dsl.update(VARIANT_OPTION_VALUES)
                    .set(VARIANT_OPTION_VALUES.POSITION, i)
                    .set(VARIANT_OPTION_VALUES.UPDATED_AT, timestamp(now))
                    .set(VARIANT_OPTION_VALUES.UPDATED_BY, actor)
                    .where(VARIANT_OPTION_VALUES.ID.eq(orderedIds.get(i)))
                    .and(VARIANT_OPTION_VALUES.OPTION_ID.eq(optionId))
                    .and(VARIANT_OPTION_VALUES.POSITION.ne(i))
                    .execute();
        }
        dsl.execute("SET CONSTRAINTS variant_option_values_position_unique IMMEDIATE");
        return find(optionId);
    }

    private void advance(UUID id, long expectedVersion, UUID actor, Instant now) {
        int changed = dsl.update(VARIANT_OPTIONS)
                .set(VARIANT_OPTIONS.VERSION, VARIANT_OPTIONS.VERSION.plus(1L))
                .set(VARIANT_OPTIONS.UPDATED_AT, timestamp(now))
                .set(VARIANT_OPTIONS.UPDATED_BY, actor)
                .where(VARIANT_OPTIONS.ID.eq(id).and(VARIANT_OPTIONS.VERSION.eq(expectedVersion)))
                .execute();
        if (changed != 1) {
            if (dsl.fetchExists(dsl.selectOne().from(VARIANT_OPTIONS).where(VARIANT_OPTIONS.ID.eq(id)))) {
                throw new BusinessException(
                        VariantOptionError.VARIANT_OPTION_VERSION_CONFLICT, "The Variant Option has changed.");
            }
            throw optionNotFound();
        }
    }

    private static OffsetDateTime timestamp(Instant value) {
        return value.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(OffsetDateTime value) {
        return value.toInstant();
    }

    private static BusinessException optionNotFound() {
        return new BusinessException(VariantOptionError.VARIANT_OPTION_NOT_FOUND, "The Variant Option does not exist.");
    }
}
