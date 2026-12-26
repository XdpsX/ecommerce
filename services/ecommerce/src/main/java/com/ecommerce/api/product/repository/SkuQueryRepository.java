package com.ecommerce.api.product.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.product.dto.ProductPriceRange;
import com.ecommerce.api.product.dto.SkuListQuery;
import com.ecommerce.api.product.dto.SkuPage;
import com.ecommerce.api.product.dto.SkuView;
import com.ecommerce.api.shared.model.Status;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class SkuQueryRepository {
    private final DSLContext dsl;

    public SkuPage findPage(
            UUID shopId, UUID productId, SkuListQuery query, long version, Instant asOf, List<UUID> configuredOptions) {
        StringBuilder where = new StringBuilder(" WHERE s.shop_id = ? AND s.product_id = ?");
        List<Object> bindings = new ArrayList<>(List.of(shopId, productId));
        if (query.q() != null) {
            where.append(
                    " AND (position(lower(?) IN lower(s.code)) > 0 OR position(lower(?) IN lower(coalesce(s.barcode, ''))) > 0)");
            bindings.add(query.q());
            bindings.add(query.q());
        }
        if (query.exactCode() != null) {
            where.append(" AND s.code = ?");
            bindings.add(query.exactCode());
        }
        if (query.status() != null) {
            where.append(" AND s.status = ?");
            bindings.add(query.status().name());
        }
        long total = ((Number) dsl.fetchValue("SELECT count(*) FROM skus s" + where, bindings.toArray())).longValue();
        long offset = (long) query.page() * query.size();
        if (offset > Integer.MAX_VALUE || offset >= total)
            return new SkuPage(
                    List.of(), total, totalPages(total, query.size()), query.page(), query.size(), version, asOf);
        List<Object> rowBindings = new ArrayList<>(bindings);
        rowBindings.add(query.size());
        rowBindings.add((int) offset);
        List<SkuRow> rows = dsl.fetch(
                        "SELECT s.id, s.shop_id, s.product_id, s.code, s.combination_key, s.barcode, s.status, "
                                + "s.base_price, s.sale_price, s.sale_starts_at, s.sale_ends_at, s.created_at, s.created_by, s.updated_at, s.updated_by "
                                + "FROM skus s"
                                + where
                                + " ORDER BY s.code COLLATE \"C\", s.id LIMIT ? OFFSET ?",
                        rowBindings.toArray())
                .map(SkuQueryRepository::skuRow);
        return new SkuPage(
                views(rows, configuredOptions, version, asOf),
                total,
                totalPages(total, query.size()),
                query.page(),
                query.size(),
                version,
                asOf);
    }

    public SkuView findOne(
            UUID shopId, UUID productId, UUID skuId, long version, Instant asOf, List<UUID> configuredOptions) {
        List<SkuRow> rows = dsl.fetch(
                        "SELECT s.id, s.shop_id, s.product_id, s.code, s.combination_key, s.barcode, s.status, "
                                + "s.base_price, s.sale_price, s.sale_starts_at, s.sale_ends_at, s.created_at, s.created_by, s.updated_at, s.updated_by "
                                + "FROM skus s WHERE s.shop_id = ? AND s.product_id = ? AND s.id = ?",
                        shopId,
                        productId,
                        skuId)
                .map(SkuQueryRepository::skuRow);
        return views(rows, configuredOptions, version, asOf).stream()
                .findFirst()
                .orElse(null);
    }

    public Set<String> existingCodes(UUID shopId, List<String> codes) {
        if (codes.isEmpty()) return Set.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(codes.size(), "?"));
        List<Object> bindings = new ArrayList<>();
        bindings.add(shopId);
        bindings.addAll(codes);
        return new HashSet<>(dsl.fetch(
                        "SELECT code FROM skus WHERE shop_id = ? AND code IN (" + placeholders + ")",
                        bindings.toArray())
                .getValues(0, String.class));
    }

    public Set<String> existingCombinations(UUID productId, List<String> combinations) {
        if (combinations.isEmpty()) return Set.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(combinations.size(), "?"));
        List<Object> bindings = new ArrayList<>();
        bindings.add(productId);
        bindings.addAll(combinations);
        return new HashSet<>(dsl.fetch(
                        "SELECT combination_key FROM skus WHERE product_id = ? AND combination_key IN (" + placeholders
                                + ")",
                        bindings.toArray())
                .getValues(0, String.class));
    }

    public SkuView findShopCode(UUID shopId, String code, Instant asOf) {
        List<SkuRow> rows = dsl.fetch(
                        "SELECT s.id, s.shop_id, s.product_id, s.code, s.combination_key, s.barcode, s.status, "
                                + "s.base_price, s.sale_price, s.sale_starts_at, s.sale_ends_at, s.created_at, s.created_by, s.updated_at, s.updated_by "
                                + "FROM skus s WHERE s.shop_id = ? AND s.code = ?",
                        shopId,
                        code)
                .map(SkuQueryRepository::skuRow);
        return views(rows, List.of(), 0L, asOf).stream().findFirst().orElse(null);
    }

    public List<SkuView> findCombinations(
            UUID shopId,
            UUID productId,
            List<String> combinationKeys,
            long version,
            Instant asOf,
            List<UUID> configuredOptions) {
        String placeholders = String.join(",", java.util.Collections.nCopies(combinationKeys.size(), "?"));
        List<Object> bindings = new ArrayList<>(List.of(shopId, productId));
        bindings.addAll(combinationKeys);
        List<SkuRow> rows = dsl.fetch(
                        "SELECT s.id, s.shop_id, s.product_id, s.code, s.combination_key, s.barcode, s.status, "
                                + "s.base_price, s.sale_price, s.sale_starts_at, s.sale_ends_at, s.created_at, s.created_by, s.updated_at, s.updated_by "
                                + "FROM skus s WHERE s.shop_id = ? AND s.product_id = ? AND s.combination_key IN ("
                                + placeholders
                                + ") ORDER BY s.code COLLATE \"C\", s.id",
                        bindings.toArray())
                .map(SkuQueryRepository::skuRow);
        return views(rows, configuredOptions, version, asOf);
    }

    private List<SkuView> views(List<SkuRow> rows, List<UUID> configuredOptions, long version, Instant asOf) {
        if (rows.isEmpty()) return List.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(rows.size(), "?"));
        List<Object> bindings =
                rows.stream().map(SkuRow::id).map(id -> (Object) id).toList();
        Map<UUID, List<SkuView.Selection>> selections = new HashMap<>();
        dsl.fetch(
                        "SELECT sov.sku_id, sov.option_id, vo.code AS option_code, vo.name AS option_name, "
                                + "sov.value_id, vov.code AS value_code, vov.name AS value_name, "
                                + "(vo.status = 'ACTIVE' AND vov.status = 'ACTIVE') AS active "
                                + "FROM sku_option_values sov JOIN variant_options vo ON vo.id = sov.option_id "
                                + "JOIN variant_option_values vov ON vov.option_id = sov.option_id AND vov.id = sov.value_id "
                                + "WHERE sov.sku_id IN (" + placeholders + ") ORDER BY sov.sku_id, sov.option_id",
                        bindings.toArray())
                .forEach(row -> selections
                        .computeIfAbsent(row.get("sku_id", UUID.class), ignored -> new ArrayList<>())
                        .add(new SkuView.Selection(
                                row.get("option_id", UUID.class),
                                row.get("option_code", String.class),
                                row.get("option_name", String.class),
                                row.get("value_id", UUID.class),
                                row.get("value_code", String.class),
                                row.get("value_name", String.class),
                                row.get("active", Boolean.class))));
        Map<UUID, org.jooq.Record> images = new HashMap<>();
        dsl.fetch(
                        "SELECT s.id AS sku_id, s.image_gallery_entry_id, g.media_id, g.url, g.thumbnail_url, g.preview_url "
                                + "FROM skus s LEFT JOIN product_gallery_entries g ON g.product_id = s.product_id AND "
                                + "((s.image_gallery_entry_id IS NOT NULL AND g.id = s.image_gallery_entry_id) OR "
                                + "(s.image_gallery_entry_id IS NULL AND g.position = 0)) WHERE s.id IN ("
                                + placeholders + ")",
                        bindings.toArray())
                .forEach(row -> images.put(row.get("sku_id", UUID.class), row));
        Set<UUID> dimensions = Set.copyOf(configuredOptions);
        return rows.stream()
                .map(row -> {
                    List<SkuView.Selection> selected = selections.getOrDefault(row.id(), List.of());
                    Set<UUID> selectedOptions = selected.stream()
                            .map(SkuView.Selection::optionId)
                            .collect(java.util.stream.Collectors.toSet());
                    boolean compatible = dimensions.equals(selectedOptions);
                    String saleState = row.salePrice() == null || row.saleStartsAt() == null || row.saleEndsAt() == null
                            ? "NONE"
                            : asOf.isBefore(row.saleStartsAt())
                                    ? "UPCOMING"
                                    : asOf.isBefore(row.saleEndsAt()) ? "ACTIVE" : "EXPIRED";
                    String effectivePrice = row.basePrice() == null
                            ? null
                            : "ACTIVE".equals(saleState) ? amount(row.salePrice()) : amount(row.basePrice());
                    var image = images.get(row.id());
                    return new SkuView(
                            row.id(),
                            row.shopId(),
                            row.productId(),
                            row.code(),
                            row.combinationKey(),
                            selected,
                            row.barcode(),
                            Status.valueOf(row.status()),
                            amount(row.basePrice()),
                            amount(row.salePrice()),
                            row.saleStartsAt(),
                            row.saleEndsAt(),
                            effectivePrice,
                            saleState,
                            compatible,
                            version,
                            "VND",
                            asOf,
                            row.createdAt(),
                            row.createdBy(),
                            row.updatedAt(),
                            row.updatedBy(),
                            image == null ? null : image.get("image_gallery_entry_id", UUID.class),
                            image == null || image.get("media_id") == null
                                    ? null
                                    : new com.ecommerce.api.shared.model.PublicMediaImage(
                                            image.get("media_id", UUID.class), image.get("url", String.class),
                                            image.get("thumbnail_url", String.class),
                                                    image.get("preview_url", String.class)));
                })
                .toList();
    }

    private static SkuRow skuRow(org.jooq.Record row) {
        return new SkuRow(
                row.get("id", UUID.class),
                row.get("shop_id", UUID.class),
                row.get("product_id", UUID.class),
                row.get("code", String.class),
                row.get("combination_key", String.class),
                row.get("barcode", String.class),
                row.get("status", String.class),
                row.get("base_price", BigDecimal.class),
                row.get("sale_price", BigDecimal.class),
                instant(row.get("sale_starts_at", OffsetDateTime.class)),
                instant(row.get("sale_ends_at", OffsetDateTime.class)),
                instant(row.get("created_at", OffsetDateTime.class)),
                row.get("created_by", UUID.class),
                instant(row.get("updated_at", OffsetDateTime.class)),
                row.get("updated_by", UUID.class));
    }

    private static String amount(BigDecimal value) {
        return value == null ? null : value.toBigIntegerExact().toString();
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    public List<SelectionId> selectionIds(UUID skuId) {
        return dsl.fetch("SELECT option_id, value_id FROM sku_option_values WHERE sku_id = ?", skuId)
                .map(row -> new SelectionId(row.get("option_id", UUID.class), row.get("value_id", UUID.class)));
    }

    public Map<UUID, ProductPriceRange> priceRanges(List<UUID> productIds, Instant asOf) {
        if (productIds.isEmpty()) return Map.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(productIds.size(), "?"));
        String sql =
                "SELECT s.product_id, min(CASE WHEN s.sale_price IS NOT NULL AND s.sale_starts_at <= ?::timestamptz AND ?::timestamptz < s.sale_ends_at "
                        + "THEN s.sale_price ELSE s.base_price END) AS min_price, max(CASE WHEN s.sale_price IS NOT NULL AND s.sale_starts_at <= ?::timestamptz AND ?::timestamptz < s.sale_ends_at "
                        + "THEN s.sale_price ELSE s.base_price END) AS max_price FROM skus s WHERE s.status = 'ACTIVE' AND s.base_price IS NOT NULL "
                        + "AND s.product_id IN (" + placeholders
                        + ") AND (SELECT count(*) FROM product_options po WHERE po.product_id = s.product_id) = "
                        + "(SELECT count(*) FROM sku_option_values sov WHERE sov.sku_id = s.id) AND NOT EXISTS "
                        + "(SELECT 1 FROM sku_option_values sov WHERE sov.sku_id = s.id AND NOT EXISTS "
                        + "(SELECT 1 FROM product_options po WHERE po.product_id = s.product_id AND po.option_id = sov.option_id)) GROUP BY s.product_id";
        List<Object> bindings =
                new ArrayList<>(List.of(timestamp(asOf), timestamp(asOf), timestamp(asOf), timestamp(asOf)));
        bindings.addAll(productIds);
        Map<UUID, ProductPriceRange> result = new HashMap<>();
        dsl.fetch(sql, bindings.toArray())
                .forEach(row -> result.put(
                        row.get("product_id", UUID.class),
                        new ProductPriceRange(
                                amount(row.get("min_price", BigDecimal.class)),
                                amount(row.get("max_price", BigDecimal.class)),
                                "VND",
                                asOf)));
        return result;
    }

    private static OffsetDateTime timestamp(Instant value) {
        return value.atOffset(java.time.ZoneOffset.UTC);
    }

    private static int totalPages(long total, int size) {
        return Math.toIntExact((total + size - 1) / size);
    }

    private record SkuRow(
            UUID id,
            UUID shopId,
            UUID productId,
            String code,
            String combinationKey,
            String barcode,
            String status,
            BigDecimal basePrice,
            BigDecimal salePrice,
            Instant saleStartsAt,
            Instant saleEndsAt,
            Instant createdAt,
            UUID createdBy,
            Instant updatedAt,
            UUID updatedBy) {}

    public record SelectionId(UUID optionId, UUID valueId) {}
}
