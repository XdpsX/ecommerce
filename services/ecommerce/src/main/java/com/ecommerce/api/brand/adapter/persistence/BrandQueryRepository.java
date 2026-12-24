package com.ecommerce.api.brand.adapter.persistence;

import static com.ecommerce.api.generated.jooq.tables.Brands.BRANDS;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandListQuery;
import com.ecommerce.api.brand.application.model.BrandLookupItem;
import com.ecommerce.api.brand.application.model.BrandLookupQuery;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class BrandQueryRepository {
    private final org.jooq.DSLContext dsl;

    public void setLocalWriteTimeouts() {
        dsl.execute("SET LOCAL lock_timeout = '2s'");
        dsl.execute("SET LOCAL statement_timeout = '10s'");
    }

    public boolean lockAssignable(UUID id) {
        return dsl.select(BRANDS.ID)
                        .from(BRANDS)
                        .where(BRANDS.ID.eq(id).and(BRANDS.STATUS.eq("ACTIVE")))
                        .forShare()
                        .fetchOne()
                != null;
    }

    public boolean isAssignable(UUID id) {
        return dsl.fetchExists(
                dsl.selectOne().from(BRANDS).where(BRANDS.ID.eq(id).and(BRANDS.STATUS.eq("ACTIVE"))));
    }

    public boolean isReferencedByProduct(UUID id) {
        return dsl.fetchExists(org.jooq
                .impl
                .DSL
                .selectOne()
                .from("products")
                .where(org.jooq.impl.DSL.field("brand_id", UUID.class).eq(id)));
    }

    public Page<BrandLookupItem> findAssignablePage(BrandLookupQuery query) {
        var pageable = PageRequest.of(query.page(), query.size());
        Condition where = BRANDS.STATUS.eq("ACTIVE");
        if (query.q() != null) {
            var search = DSL.val(query.q(), String.class);
            where = where.and(DSL.condition("position(lower({0}) in lower({1})) > 0", search, BRANDS.NAME)
                    .or(DSL.condition("{0}::text = {1}", BRANDS.ID, search)));
        }
        long total = dsl.selectCount().from(BRANDS).where(where).fetchOne(0, Long.class);
        long offset = pageable.getOffset();
        if (offset > Integer.MAX_VALUE || offset >= total) return new PageImpl<>(List.of(), pageable, total);
        List<BrandLookupItem> content = dsl.select(BRANDS.ID, BRANDS.NAME)
                .from(BRANDS)
                .where(where)
                .orderBy(
                        DSL.field(
                                        "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC) COLLATE \"C\"",
                                        String.class, BRANDS.NAME)
                                .asc(),
                        BRANDS.ID.asc())
                .limit(query.size())
                .offset((int) offset)
                .fetch(row -> new BrandLookupItem(row.get(BRANDS.ID), row.get(BRANDS.NAME)));
        return new PageImpl<>(content, pageable, total);
    }

    public Page<BrandData> findPage(BrandListQuery query) {
        var pageable = PageRequest.of(query.page(), query.size());
        Condition where = where(query);
        long total = dsl.selectCount().from(BRANDS).where(where).fetchOne(0, Long.class);
        long offset = pageable.getOffset();
        if (offset > Integer.MAX_VALUE || offset >= total) return new PageImpl<>(List.of(), pageable, total);

        Field<String> nameOrder = DSL.field(
                "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC) COLLATE \"C\"",
                String.class, BRANDS.NAME);
        Field<?> order = switch (query.sortBy()) {
            case "name" -> nameOrder;
            case "updatedAt" -> BRANDS.UPDATED_AT;
            case "createdAt" -> BRANDS.CREATED_AT;
            default -> throw new IllegalArgumentException("Unsupported Brand sort field.");
        };
        var ordered = "asc".equals(query.sortDirection()) ? order.asc() : order.desc();
        List<BrandData> content = dsl.select(
                        BRANDS.ID,
                        BRANDS.NAME,
                        BRANDS.SLUG,
                        BRANDS.DESCRIPTION,
                        BRANDS.LOGO_ASSET_ID,
                        BRANDS.STATUS,
                        BRANDS.VISIBILITY,
                        BRANDS.VERSION,
                        BRANDS.CREATED_AT,
                        BRANDS.CREATED_BY,
                        BRANDS.UPDATED_AT,
                        BRANDS.UPDATED_BY,
                        BRANDS.LOGO_URL,
                        BRANDS.LOGO_THUMBNAIL_URL,
                        BRANDS.LOGO_PREVIEW_URL)
                .from(BRANDS)
                .where(where)
                .orderBy(ordered, BRANDS.ID.asc())
                .limit(query.size())
                .offset((int) offset)
                .fetch(row -> new BrandData(
                        row.get(BRANDS.ID),
                        row.get(BRANDS.NAME),
                        row.get(BRANDS.SLUG),
                        row.get(BRANDS.DESCRIPTION),
                        row.get(BRANDS.LOGO_ASSET_ID),
                        row.get(BRANDS.STATUS),
                        row.get(BRANDS.VISIBILITY),
                        row.get(BRANDS.VERSION),
                        row.get(BRANDS.CREATED_AT).toInstant(),
                        row.get(BRANDS.CREATED_BY),
                        row.get(BRANDS.UPDATED_AT).toInstant(),
                        row.get(BRANDS.UPDATED_BY),
                        row.get(BRANDS.LOGO_URL),
                        row.get(BRANDS.LOGO_THUMBNAIL_URL),
                        row.get(BRANDS.LOGO_PREVIEW_URL)));
        return new PageImpl<>(content, pageable, total);
    }

    public Set<String> findExistingSlugs(List<String> slugs) {
        if (slugs.isEmpty()) return Set.of();
        return new HashSet<>(dsl.select(BRANDS.SLUG)
                .from(BRANDS)
                .where(BRANDS.SLUG.in(slugs))
                .fetch(BRANDS.SLUG));
    }

    private static Condition where(BrandListQuery query) {
        Condition where = DSL.trueCondition();
        if (query.q() != null) {
            Field<String> term =
                    DSL.val(java.text.Normalizer.normalize(query.q(), java.text.Normalizer.Form.NFC), String.class);
            Field<String> foldedTerm = DSL.field(
                    "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC)", String.class, term);
            Field<String> foldedName = DSL.field(
                    "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC)", String.class, BRANDS.NAME);
            where = where.and(DSL.condition("position({0} IN {1}) > 0", foldedTerm, foldedName)
                    .or(DSL.condition("position(lower({0}) IN lower({1})) > 0", term, BRANDS.SLUG)));
        }
        if (query.status() != null)
            where = where.and(BRANDS.STATUS.eq(query.status().name()));
        if (query.visibility() != null)
            where = where.and(BRANDS.VISIBILITY.eq(query.visibility().name()));
        return where;
    }
}
