package com.ecommerce.api.product.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.ecommerce.api.shared.model.Status;

import lombok.Getter;

@Entity
@Table(name = "skus")
@Getter
public class SkuEntity {
    @Id
    UUID id;

    @Column(name = "shop_id", nullable = false, updatable = false)
    UUID shopId;

    @Column(name = "product_id", nullable = false, updatable = false)
    UUID productId;

    @Column(nullable = false, length = 64, updatable = false)
    String code;

    @Column(name = "combination_key", nullable = false, updatable = false)
    String combinationKey;

    @Column(length = 128)
    String barcode;

    @Column(nullable = false)
    String status;

    @Column(name = "base_price", precision = 20, scale = 0)
    BigDecimal basePrice;

    @Column(name = "sale_price", precision = 20, scale = 0)
    BigDecimal salePrice;

    @Column(name = "sale_starts_at")
    Instant saleStartsAt;

    @Column(name = "sale_ends_at")
    Instant saleEndsAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    Instant createdAt;

    @Column(name = "created_by", nullable = false, updatable = false)
    UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    Instant updatedAt;

    @Column(name = "updated_by", nullable = false)
    UUID updatedBy;

    protected SkuEntity() {}

    public static SkuEntity create(
            UUID id,
            UUID shopId,
            UUID productId,
            String code,
            String combinationKey,
            String barcode,
            Instant now,
            UUID actor) {
        SkuEntity sku = new SkuEntity();
        sku.id = id;
        sku.shopId = shopId;
        sku.productId = productId;
        sku.code = code;
        sku.combinationKey = combinationKey;
        sku.barcode = barcode;
        sku.status = Status.INACTIVE.name();
        sku.createdAt = now;
        sku.createdBy = actor;
        sku.updatedAt = now;
        sku.updatedBy = actor;
        return sku;
    }

    public boolean update(String barcode, Status status, Instant now, UUID actor) {
        boolean changed = !java.util.Objects.equals(this.barcode, barcode) || !this.status.equals(status.name());
        if (!changed) return false;
        this.barcode = barcode;
        this.status = status.name();
        this.updatedAt = now;
        this.updatedBy = actor;
        return true;
    }

    public boolean updatePrice(
            java.math.BigDecimal basePrice,
            java.math.BigDecimal salePrice,
            Instant saleStartsAt,
            Instant saleEndsAt,
            Instant now,
            UUID actor) {
        boolean changed = !java.util.Objects.equals(this.basePrice, basePrice)
                || !java.util.Objects.equals(this.salePrice, salePrice)
                || !java.util.Objects.equals(this.saleStartsAt, saleStartsAt)
                || !java.util.Objects.equals(this.saleEndsAt, saleEndsAt);
        if (!changed) return false;
        this.basePrice = basePrice;
        this.salePrice = salePrice;
        this.saleStartsAt = saleStartsAt;
        this.saleEndsAt = saleEndsAt;
        this.updatedAt = now;
        this.updatedBy = actor;
        return true;
    }
}
