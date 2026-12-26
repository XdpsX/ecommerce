package com.ecommerce.api.product.repository;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.product.dto.ProductGalleryView.Entry;
import com.ecommerce.api.shared.model.PublicMediaImage;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ProductGalleryRepository {
    private final DSLContext dsl;

    public List<Entry> find(UUID productId) {
        return dsl.fetch(
                        "SELECT g.*, (SELECT count(*) FROM skus s WHERE s.product_id = g.product_id AND s.image_gallery_entry_id = g.id) AS reference_count "
                                + "FROM product_gallery_entries g WHERE g.product_id = ? ORDER BY g.position",
                        productId)
                .map(row -> new Entry(
                        row.get("id", UUID.class),
                        row.get("media_id", UUID.class),
                        row.get("position", Integer.class),
                        new PublicMediaImage(
                                row.get("media_id", UUID.class),
                                row.get("url", String.class),
                                row.get("thumbnail_url", String.class),
                                row.get("preview_url", String.class)),
                        row.get("reference_count", Long.class)));
    }

    public int clearSkuImages(UUID productId, Set<UUID> entryIds, Instant now, UUID actor) {
        int cleared = 0;
        for (UUID entryId : entryIds) {
            cleared += dsl.execute(
                    "UPDATE skus SET image_gallery_entry_id = NULL, updated_at = ?::timestamptz, updated_by = ? WHERE product_id = ? AND image_gallery_entry_id = ?",
                    now,
                    actor,
                    productId,
                    entryId);
        }
        return cleared;
    }

    public void remove(UUID productId, UUID entryId) {
        dsl.execute("DELETE FROM product_gallery_entries WHERE product_id = ? AND id = ?", productId, entryId);
    }

    public void save(UUID productId, Entry entry, boolean existing) {
        if (existing) {
            dsl.execute(
                    "UPDATE product_gallery_entries SET media_id = ?, position = ?, url = ?, thumbnail_url = ?, preview_url = ? WHERE product_id = ? AND id = ?",
                    entry.mediaId(),
                    entry.position(),
                    entry.image().url(),
                    entry.image().thumbnailUrl(),
                    entry.image().previewUrl(),
                    productId,
                    entry.id());
        } else {
            dsl.execute(
                    "INSERT INTO product_gallery_entries(id, product_id, media_id, position, url, thumbnail_url, preview_url) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    entry.id(),
                    productId,
                    entry.mediaId(),
                    entry.position(),
                    entry.image().url(),
                    entry.image().thumbnailUrl(),
                    entry.image().previewUrl());
        }
    }

    public int updateSkuImage(UUID shopId, UUID productId, UUID skuId, UUID entryId, Instant now, UUID actor) {
        return dsl.execute(
                "UPDATE skus SET image_gallery_entry_id = ?, updated_at = ?::timestamptz, updated_by = ? WHERE shop_id = ? AND product_id = ? AND id = ? AND image_gallery_entry_id IS DISTINCT FROM ?",
                entryId,
                now,
                actor,
                shopId,
                productId,
                skuId,
                entryId);
    }
}
