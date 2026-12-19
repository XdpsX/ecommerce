package com.ecommerce.media.asset.adapter.persistence;

import static com.ecommerce.media.generated.jooq.tables.MediaAssets.MEDIA_ASSETS;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.media.asset.application.port.MediaAssetRepository;
import com.ecommerce.media.asset.domain.AssetStatus;
import com.ecommerce.media.asset.domain.MediaAsset;
import com.ecommerce.media.asset.domain.MediaScope;
import com.ecommerce.media.generated.jooq.tables.records.MediaAssetsRecord;

@Repository
class JooqMediaAssetRepository implements MediaAssetRepository {
    private final DSLContext dsl;
    private final SpringDataMediaAssetRepository assets;

    JooqMediaAssetRepository(DSLContext dsl, SpringDataMediaAssetRepository assets) {
        this.dsl = dsl;
        this.assets = assets;
    }

    @Override
    @Transactional
    public void createUploading(MediaAsset asset) {
        assets.save(MediaAssetEntity.uploading(asset));
    }

    @Override
    @Transactional
    public boolean markReady(UUID id, MediaScope scope, String providerAssetId, Instant now) {
        return dsl.update(MEDIA_ASSETS)
                        .set(MEDIA_ASSETS.STATUS, AssetStatus.READY.name())
                        .set(MEDIA_ASSETS.PROVIDER_ASSET_ID, providerAssetId)
                        .set(MEDIA_ASSETS.UPLOADED_AT, dateTime(now))
                        .set(MEDIA_ASSETS.UPDATED_AT, dateTime(now))
                        .set(MEDIA_ASSETS.NEXT_ATTEMPT_AT, (OffsetDateTime) null)
                        .set(MEDIA_ASSETS.VERSION, MEDIA_ASSETS.VERSION.plus(1))
                        .where(MEDIA_ASSETS.ID.eq(id))
                        .and(scopeCondition(scope))
                        .and(MEDIA_ASSETS.STATUS.eq(AssetStatus.UPLOADING.name()))
                        .execute()
                == 1;
    }

    @Override
    @Transactional
    public void markAmbiguousUpload(UUID id, MediaScope scope, String errorCategory, Instant retryAt, Instant now) {
        dsl.update(MEDIA_ASSETS)
                .set(MEDIA_ASSETS.STATUS, AssetStatus.AMBIGUOUS_UPLOAD.name())
                .set(MEDIA_ASSETS.LAST_ERROR_CATEGORY, errorCategory)
                .set(MEDIA_ASSETS.NEXT_ATTEMPT_AT, dateTime(retryAt))
                .set(MEDIA_ASSETS.LEASE_ID, (UUID) null)
                .set(MEDIA_ASSETS.LEASE_UNTIL, (OffsetDateTime) null)
                .set(MEDIA_ASSETS.UPDATED_AT, dateTime(now))
                .set(MEDIA_ASSETS.VERSION, MEDIA_ASSETS.VERSION.plus(1))
                .where(MEDIA_ASSETS.ID.eq(id))
                .and(scopeCondition(scope))
                .and(MEDIA_ASSETS.STATUS.eq(AssetStatus.UPLOADING.name()))
                .and(MEDIA_ASSETS.LEASE_ID.isNull())
                .execute();
    }

    @Override
    public Optional<MediaAsset> find(UUID id) {
        return assets.findById(id).map(MediaAssetEntity::toDomain);
    }

    @Override
    public Optional<MediaAsset> find(UUID id, MediaScope scope) {
        return assets.findById(id)
                .filter(entity -> entity.scopeType.equals(scope.type().name())
                        && java.util.Objects.equals(entity.shopId, scope.shopId()))
                .map(MediaAssetEntity::toDomain);
    }

    @Override
    @Transactional
    public boolean queueDeletion(UUID id, MediaScope scope, Instant now) {
        return dsl.update(MEDIA_ASSETS)
                        .set(MEDIA_ASSETS.STATUS, AssetStatus.DELETE_PENDING.name())
                        .set(MEDIA_ASSETS.DELETE_REQUESTED_AT, dateTime(now))
                        .set(MEDIA_ASSETS.NEXT_ATTEMPT_AT, dateTime(now))
                        .set(MEDIA_ASSETS.UPDATED_AT, dateTime(now))
                        .set(MEDIA_ASSETS.VERSION, MEDIA_ASSETS.VERSION.plus(1))
                        .where(MEDIA_ASSETS.ID.eq(id))
                        .and(scopeCondition(scope))
                        .and(MEDIA_ASSETS.STATUS.eq(AssetStatus.READY.name()))
                        .execute()
                == 1;
    }

    @Override
    @Transactional
    public List<MediaAsset> claimCleanup(Instant now, Instant abandonedBefore, Instant leaseUntil, int batchSize) {
        UUID leaseId = UUID.randomUUID();
        String sql = "WITH due AS (SELECT id FROM media_assets WHERE "
                + "((status IN ('DELETE_PENDING', 'CLEANUP_PENDING', 'AMBIGUOUS_UPLOAD') AND "
                + "((lease_until IS NULL AND next_attempt_at <= CAST(? AS TIMESTAMPTZ)) OR lease_until <= CAST(? AS TIMESTAMPTZ))) "
                + "OR (status = 'UPLOADING' AND created_at <= CAST(? AS TIMESTAMPTZ) "
                + "AND (lease_until IS NULL OR lease_until <= CAST(? AS TIMESTAMPTZ)))) "
                + "ORDER BY COALESCE(next_attempt_at, created_at) LIMIT ? FOR UPDATE SKIP LOCKED) "
                + "UPDATE media_assets a SET status = CASE WHEN a.status = 'UPLOADING' THEN 'AMBIGUOUS_UPLOAD' ELSE a.status END, "
                + "last_error_category = CASE WHEN a.status = 'UPLOADING' THEN 'UPLOAD_OUTCOME_UNKNOWN' ELSE a.last_error_category END, "
                + "cleanup_attempts = cleanup_attempts + 1, next_attempt_at = NULL, lease_id = ?, "
                + "lease_until = CAST(? AS TIMESTAMPTZ), updated_at = CAST(? AS TIMESTAMPTZ), version = version + 1 "
                + "FROM due WHERE a.id = due.id RETURNING a.*";
        return dsl.fetch(
                        sql,
                        dateTime(now),
                        dateTime(now),
                        dateTime(abandonedBefore),
                        dateTime(now),
                        batchSize,
                        leaseId,
                        dateTime(leaseUntil),
                        dateTime(now))
                .map(record -> toDomain(record.into(MediaAssetsRecord.class)));
    }

    @Override
    @Transactional
    public void cleanupDeleted(UUID id, UUID leaseId, Instant now) {
        dsl.update(MEDIA_ASSETS)
                .set(MEDIA_ASSETS.STATUS, AssetStatus.DELETED.name())
                .set(MEDIA_ASSETS.DELETED_AT, dateTime(now))
                .set(MEDIA_ASSETS.NEXT_ATTEMPT_AT, (OffsetDateTime) null)
                .set(MEDIA_ASSETS.LEASE_ID, (UUID) null)
                .set(MEDIA_ASSETS.LEASE_UNTIL, (OffsetDateTime) null)
                .set(MEDIA_ASSETS.LAST_ERROR_CATEGORY, (String) null)
                .set(MEDIA_ASSETS.UPDATED_AT, dateTime(now))
                .set(MEDIA_ASSETS.VERSION, MEDIA_ASSETS.VERSION.plus(1))
                .where(MEDIA_ASSETS.ID.eq(id))
                .and(MEDIA_ASSETS.LEASE_ID.eq(leaseId))
                .and(MEDIA_ASSETS.STATUS.in("DELETE_PENDING", "CLEANUP_PENDING", "AMBIGUOUS_UPLOAD"))
                .execute();
    }

    @Override
    @Transactional
    public void cleanupAmbiguousPending(UUID id, UUID leaseId, String category, Instant retryAt, Instant now) {
        dsl.update(MEDIA_ASSETS)
                .set(MEDIA_ASSETS.STATUS, AssetStatus.AMBIGUOUS_UPLOAD.name())
                .set(MEDIA_ASSETS.LAST_ERROR_CATEGORY, category)
                .set(MEDIA_ASSETS.NEXT_ATTEMPT_AT, dateTime(retryAt))
                .set(MEDIA_ASSETS.LEASE_ID, (UUID) null)
                .set(MEDIA_ASSETS.LEASE_UNTIL, (OffsetDateTime) null)
                .set(MEDIA_ASSETS.UPDATED_AT, dateTime(now))
                .set(MEDIA_ASSETS.VERSION, MEDIA_ASSETS.VERSION.plus(1))
                .where(MEDIA_ASSETS.ID.eq(id))
                .and(MEDIA_ASSETS.LEASE_ID.eq(leaseId))
                .and(MEDIA_ASSETS.STATUS.eq(AssetStatus.AMBIGUOUS_UPLOAD.name()))
                .execute();
    }

    @Override
    @Transactional
    public void cleanupFailed(
            UUID id, UUID leaseId, boolean ambiguousUpload, String category, Instant retryAt, Instant now) {
        dsl.update(MEDIA_ASSETS)
                .set(
                        MEDIA_ASSETS.STATUS,
                        DSL.case_()
                                .when(DSL.val(ambiguousUpload), AssetStatus.AMBIGUOUS_UPLOAD.name())
                                .otherwise(MEDIA_ASSETS.STATUS))
                .set(MEDIA_ASSETS.LAST_ERROR_CATEGORY, category)
                .set(MEDIA_ASSETS.NEXT_ATTEMPT_AT, dateTime(retryAt))
                .set(MEDIA_ASSETS.LEASE_ID, (UUID) null)
                .set(MEDIA_ASSETS.LEASE_UNTIL, (OffsetDateTime) null)
                .set(MEDIA_ASSETS.UPDATED_AT, dateTime(now))
                .set(MEDIA_ASSETS.VERSION, MEDIA_ASSETS.VERSION.plus(1))
                .where(MEDIA_ASSETS.ID.eq(id))
                .and(MEDIA_ASSETS.LEASE_ID.eq(leaseId))
                .execute();
    }

    private static org.jooq.Condition scopeCondition(MediaScope scope) {
        return MEDIA_ASSETS
                .SCOPE_TYPE
                .eq(scope.type().name())
                .and(MEDIA_ASSETS.SHOP_ID.isNotDistinctFrom(scope.shopId()));
    }

    private static OffsetDateTime dateTime(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static MediaAsset toDomain(MediaAssetsRecord record) {
        return new MediaAsset(
                record.getId(),
                record.getUploaderAdministratorId(),
                AssetStatus.valueOf(record.getStatus()),
                record.getMediaType(),
                record.getByteSize(),
                record.getWidth(),
                record.getHeight(),
                record.getProviderPublicId(),
                record.getProviderAssetId(),
                instant(record.getCreatedAt()),
                instant(record.getUploadedAt()),
                instant(record.getDeleteRequestedAt()),
                instant(record.getDeletedAt()),
                record.getCleanupAttempts(),
                instant(record.getNextAttemptAt()),
                record.getLeaseId(),
                instant(record.getLeaseUntil()),
                record.getLastErrorCategory(),
                record.getVersion(),
                new MediaScope(MediaScope.Type.valueOf(record.getScopeType()), record.getShopId()),
                record.getExpectedResourceType(),
                record.getExpectedDeliveryType());
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
