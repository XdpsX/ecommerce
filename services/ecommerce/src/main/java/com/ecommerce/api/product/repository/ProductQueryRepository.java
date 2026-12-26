package com.ecommerce.api.product.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.product.dto.ProductListQuery;
import com.ecommerce.api.product.dto.ProductSummary;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProductQueryRepository {
    private final DSLContext dsl;

    public Page<ProductSummary> findPage(UUID shopId, ProductListQuery query) {
        StringBuilder where = new StringBuilder("p.shop_id = ?");
        List<Object> bindings = new ArrayList<>();
        bindings.add(shopId);
        if (query.q() != null) {
            where.append(" AND (position(lower(?::text) in lower(p.name)) > 0 "
                    + "OR position(lower(?::text) in lower(p.slug)) > 0)");
            bindings.add(query.q());
            bindings.add(query.q());
        }
        if (query.slug() != null) {
            where.append(" AND p.slug = ?");
            bindings.add(query.slug());
        }
        if (query.categoryId() != null) {
            where.append(" AND p.category_id = ?");
            bindings.add(query.categoryId());
        }
        if (query.brandId() != null) {
            where.append(" AND p.brand_id = ?");
            bindings.add(query.brandId());
        }
        Number count = (Number) dsl.fetchValue("SELECT count(*) FROM products p WHERE " + where, bindings.toArray());
        long total = count.longValue();
        PageRequest pageable = PageRequest.of(query.page(), query.size());
        long offset = pageable.getOffset();
        if (offset >= total) return new PageImpl<>(List.of(), pageable, total);

        String orderColumn = switch (query.sortBy()) {
            case "name" -> "normalize(casefold(normalize(p.name, NFC) COLLATE pg_unicode_fast), NFC) COLLATE \"C\"";
            case "updatedAt" -> "p.updated_at";
            default -> "p.created_at";
        };
        String direction = "asc".equals(query.sortDirection()) ? "ASC" : "DESC";
        List<Object> pageBindings = new ArrayList<>(bindings);
        pageBindings.add(query.size());
        pageBindings.add(offset);
        List<ProductSummary> content = dsl.fetch(
                        "WITH RECURSIVE category_states(id, parent_id, assignable, depth, path) AS ("
                                + "SELECT id, parent_id, status = 'ACTIVE', 1, ARRAY[name::text] FROM categories WHERE parent_id IS NULL "
                                + "UNION ALL SELECT c.id, c.parent_id, s.assignable AND c.status = 'ACTIVE', s.depth + 1, array_append(s.path, c.name::text) "
                                + "FROM categories c JOIN category_states s ON c.parent_id = s.id WHERE s.depth < 64) "
                                + "SELECT p.id, p.shop_id, p.name, p.slug, p.publication_status, p.category_id, c.name AS category_name, "
                                + "c.status AS category_status, c.visibility AS category_visibility, p.brand_id, b.name AS brand_name, "
                                + "b.status AS brand_status, b.visibility AS brand_visibility, COALESCE(cs.assignable, false) AS category_assignable, cs.path AS category_path, "
                                + "p.version, p.created_at, p.created_by, p.updated_at, p.updated_by, "
                                + "(p.publication_status = 'PUBLISHED' AND sh.status = 'ACTIVE' AND sh.visibility = 'PUBLIC') AS effectively_visible, "
                                + "g.media_id, g.url, g.thumbnail_url, g.preview_url "
                                + "FROM products p JOIN shops sh ON sh.id = p.shop_id LEFT JOIN product_gallery_entries g ON g.product_id = p.id AND g.position = 0 JOIN categories c ON c.id = p.category_id "
                                + "JOIN category_states cs ON cs.id = c.id LEFT JOIN brands b ON b.id = p.brand_id WHERE "
                                + where
                                + " ORDER BY "
                                + orderColumn
                                + " "
                                + direction
                                + ", p.id ASC LIMIT ? OFFSET ?",
                        pageBindings.toArray())
                .map(ProductQueryRepository::summary);
        return new PageImpl<>(content, pageable, total);
    }

    public boolean effectivelyVisible(UUID shopId, UUID productId) {
        return Boolean.TRUE.equals(dsl.fetchOne(
                        "SELECT p.publication_status = 'PUBLISHED' AND s.status = 'ACTIVE' AND s.visibility = 'PUBLIC' FROM products p JOIN shops s ON s.id = p.shop_id WHERE p.shop_id = ? AND p.id = ?",
                        shopId,
                        productId)
                .get(0, Boolean.class));
    }

    public List<String> existingSlugs(UUID shopId, List<String> candidates) {
        if (candidates.isEmpty()) return List.of();
        return dsl.select(org.jooq.impl.DSL.field("slug", String.class))
                .from("products")
                .where(org.jooq
                        .impl
                        .DSL
                        .field("shop_id", UUID.class)
                        .eq(shopId)
                        .and(org.jooq.impl.DSL.field("slug", String.class).in(candidates)))
                .fetchInto(String.class);
    }

    private static ProductSummary summary(Record row) {
        return new ProductSummary(
                row.get("id", UUID.class),
                row.get("shop_id", UUID.class),
                row.get("name", String.class),
                row.get("slug", String.class),
                row.get("publication_status", String.class),
                new com.ecommerce.api.product.dto.ProductCategoryReference(
                        row.get("category_id", UUID.class),
                        row.get("category_name", String.class),
                        List.of(row.get("category_path", String[].class)),
                        com.ecommerce.api.shared.model.Status.valueOf(row.get("category_status", String.class)),
                        com.ecommerce.api.shared.model.Visibility.valueOf(row.get("category_visibility", String.class)),
                        Boolean.TRUE.equals(row.get("category_assignable", Boolean.class))),
                row.get("brand_id", UUID.class) == null
                        ? null
                        : new com.ecommerce.api.product.dto.ProductBrandReference(
                                row.get("brand_id", UUID.class),
                                row.get("brand_name", String.class),
                                com.ecommerce.api.shared.model.Status.valueOf(row.get("brand_status", String.class)),
                                com.ecommerce.api.shared.model.Visibility.valueOf(
                                        row.get("brand_visibility", String.class)),
                                "ACTIVE".equals(row.get("brand_status", String.class))),
                row.get("version", Long.class),
                row.get("created_at", java.time.OffsetDateTime.class).toInstant(),
                row.get("created_by", UUID.class),
                row.get("updated_at", java.time.OffsetDateTime.class).toInstant(),
                row.get("updated_by", UUID.class),
                null,
                Boolean.TRUE.equals(row.get("effectively_visible", Boolean.class)),
                row.get("media_id") == null
                        ? null
                        : new com.ecommerce.api.shared.model.PublicMediaImage(
                                row.get("media_id", UUID.class), row.get("url", String.class),
                                row.get("thumbnail_url", String.class), row.get("preview_url", String.class)));
    }
}
