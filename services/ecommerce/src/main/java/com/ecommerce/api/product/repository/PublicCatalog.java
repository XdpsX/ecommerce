package com.ecommerce.api.product.repository;

import java.util.List;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class PublicCatalog {
    private final DSLContext dsl;

    public record Shop(UUID id, String name, String description) {}

    public record Card(
            UUID id, UUID shopId, String shopName, String name, String cover, String price, boolean available) {}

    public record Page<T>(List<T> items, boolean hasNext) {}

    public record Listing(Shop shop, Page<Card> products) {}

    public record Variant(UUID id, String label, String price, boolean available, Integer imageIndex) {}

    public record Detail(Shop shop, String name, String description, List<String> gallery, List<Variant> variants) {}

    private static final int SIZE = 24;
    private static final String SHOPS =
            "SELECT id,name,description FROM shops WHERE status='ACTIVE' AND visibility='PUBLIC'";
    private static final String PRODUCTS = """
 FROM products p JOIN shops h ON h.id=p.shop_id
 WHERE h.status='ACTIVE' AND h.visibility='PUBLIC' AND p.publication_status='PUBLISHED'
 """;
    // Same half-open sale interval and dimension set as SaleCatalog. Stock never hides a product.
    private static final String OFFERS = """
 SELECT s.id,s.product_id,s.image_gallery_entry_id,
 CASE WHEN s.sale_starts_at<=current_timestamp AND current_timestamp<s.sale_ends_at
 THEN s.sale_price ELSE s.base_price END AS price,
 coalesce(b.version>0 AND b.on_hand>b.reserved,false) AS available,
 CASE WHEN b.version>0 THEN b.on_hand-b.reserved ELSE 0 END AS remaining
 FROM skus s LEFT JOIN inventory_balances b ON b.sku_id=s.id AND b.shop_id=s.shop_id
 WHERE s.status='ACTIVE' AND s.base_price IS NOT NULL
 AND ARRAY(SELECT option_id FROM product_options WHERE product_id=s.product_id ORDER BY option_id)
 = ARRAY(SELECT option_id FROM sku_option_values WHERE sku_id=s.id ORDER BY option_id)
 """;

    private static final String LABEL = """
 (SELECT string_agg(o.name||': '||v.name,' · ' ORDER BY po.position)
 FROM product_options po JOIN variant_options o ON o.id=po.option_id
 JOIN sku_option_values sv ON sv.sku_id=s.id AND sv.option_id=o.id
 JOIN variant_option_values v ON v.id=sv.value_id WHERE po.product_id=s.product_id)
 """;

    public record LineFact(
            UUID skuId,
            UUID productId,
            String shopName,
            String name,
            String variant,
            String image,
            Long price,
            boolean sufficient) {}

    public List<LineFact> evaluate(UUID shopId, UUID[] skus, Integer[] quantities) {
        return dsl.fetch("""
 WITH offers AS (
 """ + OFFERS + """
 ), visible AS (
 SELECT p.id,p.name
 """ + PRODUCTS + """
 )
 SELECT a.id,a.product_id,h.name,p.name,
 CASE WHEN p.id IS NOT NULL THEN
 """ + LABEL + """
 END,
 coalesce(g.preview_url,cover.preview_url),
 CASE WHEN p.id IS NOT NULL THEN s.price::bigint END,
 coalesce(s.remaining>=r.quantity,false)
 FROM shops shop LEFT JOIN (
 """ + SHOPS + """
 ) h ON h.id=shop.id
 LEFT JOIN unnest(?::uuid[],?::integer[]) r(sku_id,quantity) ON true
 LEFT JOIN skus a ON a.shop_id=shop.id AND a.id=r.sku_id
 LEFT JOIN offers s ON s.id=a.id
 LEFT JOIN visible p ON p.id=s.product_id
 LEFT JOIN product_gallery_entries g ON g.product_id=p.id AND g.id=s.image_gallery_entry_id
 LEFT JOIN product_gallery_entries cover ON cover.product_id=p.id AND cover.position=0
 WHERE shop.id=?
 """, skus, quantities, shopId)
                .into(LineFact.class);
    }

    private static <T> Page<T> page(List<T> rows) {
        return new Page<>(rows.subList(0, Math.min(SIZE, rows.size())), rows.size() > SIZE);
    }

    public Page<Shop> shops(int index) {
        return page(dsl.fetch(SHOPS + " ORDER BY name,id LIMIT ? OFFSET ?", SIZE + 1, (long) index * SIZE)
                .into(Shop.class));
    }

    public Listing products(UUID shopId, String q, boolean inStock, int index) {
        Shop shop = shopId == null
                ? null
                : dsl.fetchOptional(SHOPS + " AND id=?", shopId)
                        .map(r -> r.into(Shop.class))
                        .orElse(null);
        if (shopId != null && shop == null) return null;
        var rows = dsl.fetch(
                """
 WITH visible AS (
 SELECT p.id,p.shop_id,h.name AS shop_name,p.name
 """ + PRODUCTS + """
 AND (?::uuid IS NULL OR p.shop_id=?::uuid)
 AND (strpos(lower(p.name),lower(?))>0 OR strpos(lower(h.name),lower(?))>0)
 ), offers AS (
 """ + OFFERS + """
 )
 SELECT p.id,p.shop_id,p.shop_name,p.name,g.preview_url,
 coalesce(min(o.price) FILTER(WHERE o.available),min(o.price))::bigint::text,
 coalesce(bool_or(o.available),false)
 FROM visible p LEFT JOIN offers o ON o.product_id=p.id
 LEFT JOIN product_gallery_entries g ON g.product_id=p.id AND g.position=0
 GROUP BY p.id,p.shop_id,p.shop_name,p.name,g.preview_url
 HAVING NOT ? OR bool_or(o.available)
 ORDER BY p.name,p.id LIMIT ? OFFSET ?
 """, shopId, shopId, q, q, inStock, SIZE + 1, (long) index * SIZE);
        return new Listing(shop, page(rows.into(Card.class)));
    }

    public Detail detail(UUID shopId, UUID productId) {
        var row = dsl.fetchOne(
                "SELECT h.name,h.description,p.name,p.description " + PRODUCTS + " AND p.shop_id=? AND p.id=?",
                shopId,
                productId);
        if (row == null) return null;
        var gallery = dsl.fetch(
                        "SELECT preview_url FROM product_gallery_entries WHERE product_id=? ORDER BY position",
                        productId)
                .getValues(0, String.class);
        var variants = dsl.fetch("""
 WITH offers AS (
 """ + OFFERS + """
 )
 SELECT s.id,
 """ + LABEL + """
 AS label,
 s.price::bigint::text,s.available,g.position
 FROM offers s LEFT JOIN product_gallery_entries g ON g.product_id=s.product_id AND g.id=s.image_gallery_entry_id
 WHERE s.product_id=? ORDER BY s.available DESC,s.price,s.id
 """, productId).into(Variant.class);
        return new Detail(
                new Shop(shopId, row.get(0, String.class), row.get(1, String.class)),
                row.get(2, String.class),
                row.get(3, String.class),
                gallery,
                variants);
    }
}
