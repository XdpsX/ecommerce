package com.ecommerce.api.category.adapter.persistence;

import static com.ecommerce.api.generated.jooq.tables.Categories.CATEGORIES;
import static com.ecommerce.api.generated.jooq.tables.CategoryStructureState.CATEGORY_STRUCTURE_STATE;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.category.application.model.CategoryData;
import com.ecommerce.api.category.application.model.CategoryListQuery;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class CategoryQueryRepository {
    private final DSLContext dsl;

    public Page<CategoryData> findPage(CategoryListQuery filter) {
        var pageable = PageRequest.of(filter.page(), filter.size());
        Condition where = DSL.trueCondition();
        if (filter.q() != null && !filter.q().isEmpty()) {
            String escaped = filter.q()
                    .toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            String pattern = "%" + escaped + "%";
            where = where.and(DSL.lower(CATEGORIES.NAME)
                    .like(pattern, '\\')
                    .or(DSL.lower(CATEGORIES.SLUG).like(pattern, '\\')));
        }
        if (filter.status() != null)
            where = where.and(CATEGORIES.STATUS.eq(filter.status().name()));
        if (filter.visibility() != null)
            where = where.and(CATEGORIES.VISIBILITY.eq(filter.visibility().name()));
        if (filter.parentId() != null) where = where.and(CATEGORIES.PARENT_ID.eq(filter.parentId()));
        if (filter.rootsOnly()) where = where.and(CATEGORIES.PARENT_ID.isNull());
        if (filter.rootId() != null) {
            where = where.and(DSL.condition(
                    "{0} in (WITH RECURSIVE subtree(id) AS (SELECT id FROM categories WHERE id = {1} "
                            + "UNION SELECT c.id FROM categories c JOIN subtree s ON c.parent_id = s.id) SELECT id FROM subtree)",
                    CATEGORIES.ID, DSL.val(filter.rootId())));
        }
        long total = dsl.selectCount().from(CATEGORIES).where(where).fetchOne(0, Long.class);
        long offset = pageable.getOffset();
        if (offset > Integer.MAX_VALUE || offset >= total) return new PageImpl<>(List.of(), pageable, total);
        Field<?> order = switch (filter.sortBy()) {
            case "createdAt" -> CATEGORIES.CREATED_AT;
            case "updatedAt" -> CATEGORIES.UPDATED_AT;
            case "name" -> CATEGORIES.NAME;
            default -> throw new IllegalArgumentException("Unsupported category sort field.");
        };
        var ordered = "asc".equals(filter.sortDirection()) ? order.asc() : order.desc();
        List<CategoryData> content = dsl.selectFrom(CATEGORIES)
                .where(where)
                .orderBy(ordered, CATEGORIES.ID.asc())
                .limit(filter.size())
                .offset((int) offset)
                .fetch(CategoryQueryRepository::data);
        return new PageImpl<>(content, pageable, total);
    }

    public boolean hierarchyWithinDepth(int maximumDepth) {
        Number depth = (Number) dsl.fetchValue("WITH RECURSIVE tree(id, depth) AS ("
                + "SELECT id, 1 FROM categories WHERE parent_id IS NULL UNION ALL "
                + "SELECT c.id, t.depth + 1 FROM categories c JOIN tree t ON c.parent_id = t.id) "
                + "SELECT COALESCE(MAX(depth), 0) FROM tree");
        return depth.intValue() <= maximumDepth;
    }

    public Map<UUID, Boolean> effectiveVisibilityFor(List<UUID> categoryIds) {
        if (categoryIds.isEmpty()) return Map.of();
        String placeholders = String.join(",", Collections.nCopies(categoryIds.size(), "?"));
        var bindings = new Object[categoryIds.size()];
        for (int i = 0; i < categoryIds.size(); i++) bindings[i] = categoryIds.get(i);
        var rows = dsl.fetch(
                "WITH RECURSIVE visibility_tree(id, parent_id, visible) AS ("
                        + "SELECT id, parent_id, status = 'ACTIVE' AND visibility = 'PUBLIC' "
                        + "FROM categories WHERE parent_id IS NULL UNION ALL "
                        + "SELECT c.id, c.parent_id, t.visible AND c.status = 'ACTIVE' AND c.visibility = 'PUBLIC' "
                        + "FROM categories c JOIN visibility_tree t ON c.parent_id = t.id) "
                        + "SELECT id, visible FROM visibility_tree WHERE id IN (" + placeholders + ")",
                bindings);
        Map<UUID, Boolean> result = new HashMap<>();
        rows.forEach(row -> result.put(row.get("id", UUID.class), row.get("visible", Boolean.class)));
        return result;
    }

    public long currentStructureRevision() {
        return dsl.select(CATEGORY_STRUCTURE_STATE.REVISION)
                .from(CATEGORY_STRUCTURE_STATE)
                .where(CATEGORY_STRUCTURE_STATE.SINGLETON_ID.eq((short) 1))
                .fetchSingle()
                .value1();
    }

    public boolean compareAndAdvanceStructureRevision(long expected) {
        return dsl.update(CATEGORY_STRUCTURE_STATE)
                        .set(CATEGORY_STRUCTURE_STATE.REVISION, CATEGORY_STRUCTURE_STATE.REVISION.plus(1L))
                        .where(CATEGORY_STRUCTURE_STATE.SINGLETON_ID.eq((short) 1))
                        .and(CATEGORY_STRUCTURE_STATE.REVISION.eq(expected))
                        .execute()
                == 1;
    }

    private static CategoryData data(Record row) {
        return new CategoryData(
                row.get(CATEGORIES.ID),
                row.get(CATEGORIES.PARENT_ID),
                row.get(CATEGORIES.NAME),
                row.get(CATEGORIES.SLUG),
                row.get(CATEGORIES.DESCRIPTION),
                row.get(CATEGORIES.IMAGE_ASSET_ID),
                row.get(CATEGORIES.STATUS),
                row.get(CATEGORIES.VISIBILITY),
                row.get(CATEGORIES.DISPLAY_ORDER),
                row.get(CATEGORIES.VERSION),
                row.get(CATEGORIES.CREATED_AT).toInstant(),
                row.get(CATEGORIES.CREATED_BY),
                row.get(CATEGORIES.UPDATED_AT).toInstant(),
                row.get(CATEGORIES.UPDATED_BY),
                row.get(CATEGORIES.IMAGE_URL),
                row.get(CATEGORIES.IMAGE_THUMBNAIL_URL),
                row.get(CATEGORIES.IMAGE_PREVIEW_URL));
    }
}
