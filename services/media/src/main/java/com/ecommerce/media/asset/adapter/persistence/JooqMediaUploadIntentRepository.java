package com.ecommerce.media.asset.adapter.persistence;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.Result;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.media.asset.application.exception.DirectUploadException;
import com.ecommerce.media.asset.application.exception.MediaPersistenceLockTimeoutException;
import com.ecommerce.media.asset.application.model.TrustedProviderInspection;
import com.ecommerce.media.asset.application.port.MediaUploadIntentRepository;
import com.ecommerce.media.asset.domain.MediaAsset;
import com.ecommerce.media.asset.domain.MediaUploadIntent;
import com.ecommerce.media.asset.domain.UploadIntentState;

@Repository
public class JooqMediaUploadIntentRepository implements MediaUploadIntentRepository {
    private static final long QUOTA_LOCK = 912_304_781L;
    private final DSLContext dsl;
    private final TransactionTemplate independentTransaction;

    public JooqMediaUploadIntentRepository(DSLContext dsl, PlatformTransactionManager transactionManager) {
        this.dsl = dsl;
        independentTransaction = new TransactionTemplate(transactionManager);
        independentTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    @Transactional
    public void createBatch(List<MediaUploadIntent> intents, QuotaLimits limits, Instant now) {
        fetch("SELECT pg_advisory_xact_lock(" + QUOTA_LOCK + ")");
        Instant day = now.atZone(ZoneOffset.UTC)
                .toLocalDate()
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
        UUID ownerId = intents.getFirst().ownerId();
        if (!issuanceEnabled()) throw new DirectUploadException(DirectUploadException.Kind.QUOTA_EXCEEDED, 60);
        long backlog = cleanupBacklog();
        Instant oldestDue = oldestRecoveryDueAt();
        if (backlog > limits.stopIssuanceBacklog()
                || oldestDue != null && oldestDue.isBefore(now.minus(limits.stopOldestRecovery()))) {
            independentTransaction.execute(status -> updateIssuanceEnabled(false, now));
            throw new DirectUploadException(DirectUploadException.Kind.QUOTA_EXCEEDED, 3_600);
        }

        reserveDaily("global", day, intents.size(), limits.globalDaily());
        reserveDaily("owner:" + ownerId, day, intents.size(), limits.perPrincipalDaily());
        int ownerActive = queryForObject(
                "SELECT COUNT(*) FROM media_upload_intents WHERE owner_id = ? AND state = 'PENDING' AND expires_at > ?",
                Integer.class,
                ownerId,
                dateTime(now));
        int globalActive = queryForObject(
                "SELECT COUNT(*) FROM media_upload_intents WHERE state = 'PENDING' AND expires_at > ?",
                Integer.class,
                dateTime(now));
        if (ownerActive + intents.size() > limits.perPrincipalActive()
                || globalActive + intents.size() > limits.globalActive()) {
            throw DirectUploadException.retry(java.time.Duration.ofSeconds(60));
        }
        for (MediaUploadIntent intent : intents) insertIntent(intent);
    }

    private void reserveDaily(String scope, Instant day, int count, int limit) {
        List<Integer> rows = fetch(
                        "INSERT INTO media_upload_quota_counters(scope_key, period_start, reserved_count) "
                                + "SELECT ?, ?, ? WHERE ? <= ? "
                                + "ON CONFLICT(scope_key, period_start) DO UPDATE SET reserved_count = "
                                + "media_upload_quota_counters.reserved_count + EXCLUDED.reserved_count "
                                + "WHERE media_upload_quota_counters.reserved_count + EXCLUDED.reserved_count <= ? "
                                + "RETURNING reserved_count",
                        scope,
                        dateTime(day),
                        count,
                        count,
                        limit,
                        limit)
                .getValues(0, Integer.class);
        if (rows.isEmpty()) throw DirectUploadException.retry(java.time.Duration.ofHours(1));
    }

    private void insertIntent(MediaUploadIntent i) {
        execute(
                "INSERT INTO media_upload_intents(id, owner_id, client_file_id, filename, declared_content_type, "
                        + "declared_size_bytes, policy_version, provider_public_id, state, created_at, signed_at, expires_at, "
                        + "next_attempt_at, discovery_due_at, discovery_resource_type, scope_type, shop_id, expected_resource_type, "
                        + "expected_delivery_type, discovery_delivery_type) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'image', ?, ?, ?, ?, ?)",
                i.id(),
                i.ownerId(),
                i.clientFileId(),
                i.filename(),
                i.declaredContentType(),
                i.declaredSizeBytes(),
                i.policyVersion(),
                i.providerPublicId(),
                i.state().name(),
                dateTime(i.createdAt()),
                dateTime(i.signedAt()),
                dateTime(i.expiresAt()),
                dateTime(i.nextAttemptAt()),
                dateTime(i.discoveryDueAt()),
                i.scope().type().name(),
                i.scope().shopId(),
                i.expectedResourceType(),
                i.expectedDeliveryType(),
                i.discoveryDeliveryType());
    }

    @Override
    public Optional<MediaUploadIntent> find(UUID id) {
        return dsl
                .fetch("SELECT * FROM media_upload_intents WHERE id = ?", id)
                .map(JooqMediaUploadIntentRepository::mapIntent)
                .stream()
                .findFirst();
    }

    @Override
    public Optional<MediaUploadIntent> findOwned(
            UUID ownerId, com.ecommerce.media.asset.domain.MediaScope scope, UUID id) {
        return dsl
                .fetch(
                        "SELECT * FROM media_upload_intents WHERE id = ? AND owner_id = ? AND scope_type = ? AND shop_id IS NOT DISTINCT FROM ?",
                        id,
                        ownerId,
                        scope.type().name(),
                        scope.shopId())
                .map(JooqMediaUploadIntentRepository::mapIntent)
                .stream()
                .findFirst();
    }

    @Override
    @Transactional
    public boolean claimForCompletion(
            UUID id,
            UUID ownerId,
            com.ecommerce.media.asset.domain.MediaScope scope,
            UUID leaseToken,
            Instant now,
            Instant leaseUntil,
            Duration maxLockWait) {
        return translateLockTimeout(() -> {
            setLocalLockTimeout(maxLockWait);
            return execute(
                            "UPDATE media_upload_intents SET lease_token = ?, lease_until = ?, version = version + 1 "
                                    + "WHERE id = ? AND owner_id = ? AND scope_type = ? AND shop_id IS NOT DISTINCT FROM ? "
                                    + "AND state = 'PENDING' AND expires_at > ? "
                                    + "AND (lease_until IS NULL OR lease_until <= ?)",
                            leaseToken,
                            dateTime(leaseUntil),
                            id,
                            ownerId,
                            scope.type().name(),
                            scope.shopId(),
                            dateTime(now),
                            dateTime(now))
                    == 1;
        });
    }

    @Override
    @Transactional
    public List<MediaUploadIntent> claimDue(Instant now, UUID leaseToken, Instant leaseUntil, int limit) {
        return fetch(
                        "WITH due AS (SELECT id FROM media_upload_intents WHERE next_attempt_at <= ? "
                                + "AND (lease_until IS NULL OR lease_until <= ?) "
                                + "ORDER BY next_attempt_at, last_recovery_claim_at NULLS FIRST, created_at LIMIT ? FOR UPDATE SKIP LOCKED) "
                                + "UPDATE media_upload_intents i SET lease_token = ?, lease_until = ?, last_recovery_claim_at = ?, version = version + 1 "
                                + "FROM due WHERE i.id = due.id RETURNING i.*",
                        dateTime(now),
                        dateTime(now),
                        limit,
                        leaseToken,
                        dateTime(leaseUntil),
                        dateTime(now))
                .map(JooqMediaUploadIntentRepository::mapIntent);
    }

    @Override
    @Transactional
    public boolean reserveProviderCall(Instant hourStart, boolean recovery, int hourlyLimit, int recoveryReserve) {
        return translateLockTimeout(() -> reserveProviderCallSql(hourStart, recovery, hourlyLimit, recoveryReserve));
    }

    @Override
    @Transactional
    public boolean reserveProviderCall(
            Instant hourStart, boolean recovery, int hourlyLimit, int recoveryReserve, Duration maxLockWait) {
        return translateLockTimeout(() -> {
            setLocalLockTimeout(maxLockWait);
            return reserveProviderCallSql(hourStart, recovery, hourlyLimit, recoveryReserve);
        });
    }

    private boolean reserveProviderCallSql(Instant hourStart, boolean recovery, int hourlyLimit, int recoveryReserve) {
        List<Integer> rows = fetch(
                        "INSERT INTO media_upload_provider_hourly_budget(hour_start, call_count, recovery_call_count) "
                                + "VALUES (?, 1, ?) ON CONFLICT(hour_start) DO UPDATE SET call_count = "
                                + "media_upload_provider_hourly_budget.call_count + 1, recovery_call_count = "
                                + "media_upload_provider_hourly_budget.recovery_call_count + EXCLUDED.recovery_call_count "
                                + "WHERE media_upload_provider_hourly_budget.call_count < ? AND "
                                + "(? OR media_upload_provider_hourly_budget.call_count - "
                                + "media_upload_provider_hourly_budget.recovery_call_count < ? - ?) RETURNING call_count",
                        dateTime(hourStart),
                        recovery ? 1 : 0,
                        hourlyLimit,
                        recovery,
                        hourlyLimit,
                        recoveryReserve)
                .getValues(0, Integer.class);
        return !rows.isEmpty();
    }

    private void setLocalLockTimeout(Duration maxLockWait) {
        long lockTimeoutMillis = Math.max(1, maxLockWait.toMillis());
        queryForObject("SELECT set_config('lock_timeout', ?, true)", String.class, lockTimeoutMillis + "ms");
    }

    @Override
    @Transactional
    public boolean completeAndCreateAsset(
            UUID intentId,
            UUID ownerId,
            com.ecommerce.media.asset.domain.MediaScope scope,
            UUID leaseToken,
            MediaAsset asset,
            TrustedProviderInspection inspection,
            Instant now,
            Duration maxLockWait) {
        return translateLockTimeout(() -> {
            setLocalLockTimeout(maxLockWait);
            List<MediaUploadIntent> locked = fetch(
                            "SELECT * FROM media_upload_intents WHERE id = ? AND owner_id = ? AND scope_type = ? "
                                    + "AND shop_id IS NOT DISTINCT FROM ? FOR UPDATE",
                            intentId,
                            ownerId,
                            scope.type().name(),
                            scope.shopId())
                    .map(JooqMediaUploadIntentRepository::mapIntent);
            if (locked.isEmpty()) return false;
            MediaUploadIntent intent = locked.getFirst();
            if (intent.state() != UploadIntentState.PENDING
                    || !leaseToken.equals(intent.leaseToken())
                    || !intent.expiresAt().isAfter(now)) return false;

            execute(
                    "INSERT INTO media_assets(id, uploader_administrator_id, status, media_type, byte_size, width, height, "
                            + "provider_public_id, provider_asset_id, created_at, updated_at, uploaded_at, version, scope_type, shop_id, "
                            + "expected_resource_type, expected_delivery_type) "
                            + "VALUES (?, ?, 'READY', ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?, ?, ?)",
                    asset.id(),
                    asset.uploaderAdministratorId(),
                    asset.mediaType(),
                    asset.byteSize(),
                    asset.width(),
                    asset.height(),
                    asset.providerPublicId(),
                    asset.providerAssetId(),
                    dateTime(now),
                    dateTime(now),
                    dateTime(now),
                    intent.scope().type().name(),
                    intent.scope().shopId(),
                    intent.expectedResourceType(),
                    intent.expectedDeliveryType());
            int linked = execute(
                    "UPDATE media_upload_intents SET state = 'COMPLETED', media_id = ?, source_bytes = ?, "
                            + "source_width = ?, source_height = ?, source_format = ?, source_evidence = ?, "
                            + "provider_asset_id = ?, final_bytes = ?, final_width = ?, final_height = ?, final_format = ?, "
                            + "final_resource_type = ?, final_delivery_type = ?, result_status = 'READY', error_code = NULL, "
                            + "next_attempt_at = ?, lease_token = NULL, lease_until = NULL, version = version + 1 "
                            + "WHERE id = ? AND state = 'PENDING' AND lease_token = ? AND expires_at > ?",
                    asset.id(),
                    inspection.sourceBytes(),
                    inspection.sourceWidth(),
                    inspection.sourceHeight(),
                    inspection.sourceFormat(),
                    inspection.sourceEvidence(),
                    inspection.assetId(),
                    inspection.finalBytes(),
                    inspection.finalWidth(),
                    inspection.finalHeight(),
                    inspection.format(),
                    inspection.resourceType(),
                    inspection.deliveryType(),
                    dateTime(now.plusSeconds(86_400)),
                    intentId,
                    leaseToken,
                    dateTime(now));
            if (linked != 1) throw new IllegalStateException("The upload intent changed during finalization.");
            return true;
        });
    }

    @Override
    @Transactional
    public boolean reject(
            UUID intentId,
            UUID leaseToken,
            String errorCode,
            Instant nextDiscoveryAt,
            Instant now,
            Duration maxLockWait) {
        return translateLockTimeout(() -> {
            setLocalLockTimeout(maxLockWait);
            return execute(
                            "UPDATE media_upload_intents SET state = 'REJECTED', result_status = 'REJECTED', error_code = ?, "
                                    + "next_attempt_at = ?, discovery_due_at = ?, lease_token = NULL, lease_until = NULL, "
                                    + "version = version + 1 WHERE id = ? AND state = 'PENDING' AND lease_token = ?",
                            errorCode,
                            dateTime(nextDiscoveryAt),
                            dateTime(nextDiscoveryAt),
                            intentId,
                            leaseToken)
                    == 1;
        });
    }

    @Override
    @Transactional
    public boolean expire(UUID intentId, UUID leaseToken, Instant nextDiscoveryAt, Instant now) {
        return execute(
                        "UPDATE media_upload_intents SET state = 'EXPIRED', result_status = 'EXPIRED', error_code = NULL, "
                                + "next_attempt_at = ?, discovery_due_at = ?, lease_token = NULL, lease_until = NULL, "
                                + "version = version + 1 WHERE id = ? AND state = 'PENDING' AND lease_token = ? AND expires_at <= ?",
                        dateTime(nextDiscoveryAt),
                        dateTime(nextDiscoveryAt),
                        intentId,
                        leaseToken,
                        dateTime(now))
                == 1;
    }

    @Override
    @Transactional
    public boolean retry(
            UUID intentId, UUID leaseToken, String category, Instant nextAttemptAt, Instant now, Duration maxLockWait) {
        return translateLockTimeout(() -> {
            setLocalLockTimeout(maxLockWait);
            return execute(
                            "UPDATE media_upload_intents SET retry_count = retry_count + 1, error_code = 'RETRYABLE', last_error_category = ?, "
                                    + "result_status = 'PENDING', next_attempt_at = ?, lease_token = NULL, lease_until = NULL, "
                                    + "version = version + 1 WHERE id = ? AND lease_token = ?",
                            safeCategory(category),
                            dateTime(nextAttemptAt),
                            intentId,
                            leaseToken)
                    == 1;
        });
    }

    @Override
    @Transactional
    public boolean scheduleInspection(String publicId, Instant now) {
        return execute(
                        "UPDATE media_upload_intents SET next_attempt_at = ?, error_code = NULL, version = version + 1 "
                                + "WHERE provider_public_id = ? AND state = 'PENDING'",
                        dateTime(now),
                        publicId)
                == 1;
    }

    @Override
    @Transactional
    public boolean saveDiscoveryProgress(
            UUID intentId,
            UUID leaseToken,
            String resourceType,
            String deliveryType,
            String cursor,
            Instant nextDueAt,
            Instant now) {
        return execute(
                        "UPDATE media_upload_intents SET discovery_resource_type = ?, discovery_delivery_type = ?, discovery_cursor = ?, "
                                + "discovery_due_at = ?, next_attempt_at = CASE WHEN EXISTS (SELECT 1 "
                                + "FROM media_upload_discovered_objects d WHERE d.intent_id = media_upload_intents.id "
                                + "AND d.state <> 'DELETED' AND d.next_attempt_at <= CAST(? AS TIMESTAMPTZ)) "
                                + "THEN CAST(? AS TIMESTAMPTZ) ELSE CAST(? AS TIMESTAMPTZ) END, "
                                + "lease_token = NULL, lease_until = NULL, "
                                + "version = version + 1 WHERE id = ? AND lease_token = ?",
                        resourceType,
                        deliveryType,
                        cursor,
                        dateTime(nextDueAt),
                        dateTime(now),
                        dateTime(now),
                        dateTime(nextDueAt),
                        intentId,
                        leaseToken)
                == 1;
    }

    @Override
    @Transactional
    public void saveDiscoveredTargets(UUID intentId, List<DirectTarget> targets, Instant now) {
        for (DirectTarget target : targets) {
            execute(
                    "INSERT INTO media_upload_discovered_objects(intent_id, resource_type, delivery_type, public_id, asset_id, state, "
                            + "next_attempt_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, 'DISCOVERED', ?, ?, ?) "
                            + "ON CONFLICT(intent_id, resource_type, delivery_type, public_id) DO UPDATE SET "
                            + "state = CASE WHEN media_upload_discovered_objects.asset_id IS DISTINCT FROM EXCLUDED.asset_id "
                            + "THEN 'DISCOVERED' ELSE media_upload_discovered_objects.state END, "
                            + "lease_token = CASE WHEN media_upload_discovered_objects.asset_id IS DISTINCT FROM EXCLUDED.asset_id "
                            + "THEN NULL ELSE media_upload_discovered_objects.lease_token END, "
                            + "lease_until = CASE WHEN media_upload_discovered_objects.asset_id IS DISTINCT FROM EXCLUDED.asset_id "
                            + "THEN NULL ELSE media_upload_discovered_objects.lease_until END, "
                            + "next_attempt_at = CASE WHEN media_upload_discovered_objects.asset_id IS DISTINCT FROM EXCLUDED.asset_id "
                            + "THEN CASE WHEN media_upload_discovered_objects.state = 'DELETE_PENDING' "
                            + "AND media_upload_discovered_objects.lease_until > EXCLUDED.next_attempt_at "
                            + "THEN media_upload_discovered_objects.lease_until ELSE EXCLUDED.next_attempt_at END "
                            + "ELSE media_upload_discovered_objects.next_attempt_at END, "
                            + "last_error_category = CASE WHEN media_upload_discovered_objects.asset_id IS DISTINCT FROM EXCLUDED.asset_id "
                            + "THEN NULL ELSE media_upload_discovered_objects.last_error_category END, "
                            + "asset_id = EXCLUDED.asset_id, "
                            + "updated_at = EXCLUDED.updated_at",
                    intentId,
                    target.resourceType(),
                    target.deliveryType(),
                    target.publicId(),
                    target.assetId(),
                    dateTime(now),
                    dateTime(now),
                    dateTime(now));
        }
    }

    @Override
    @Transactional
    public List<DiscoveredTarget> claimDiscoveredTargets(
            UUID intentId, UUID leaseToken, Instant now, Instant leaseUntil, int limit) {
        return fetch(
                        "WITH due AS (SELECT id FROM media_upload_discovered_objects WHERE intent_id = ? AND "
                                + "((state IN ('DISCOVERED', 'RETRY') AND next_attempt_at <= ?) "
                                + "OR (state = 'DELETE_PENDING' AND lease_until <= ? AND next_attempt_at <= ?)) "
                                + "ORDER BY next_attempt_at, id LIMIT ? FOR UPDATE SKIP LOCKED) "
                                + "UPDATE media_upload_discovered_objects d SET state = 'DELETE_PENDING', lease_token = ?, "
                                + "lease_until = ?, attempts = attempts + 1, updated_at = ? FROM due WHERE d.id = due.id "
                                + "RETURNING d.id, d.intent_id, d.resource_type, d.delivery_type, d.public_id, d.asset_id, d.attempts, d.lease_token",
                        intentId,
                        dateTime(now),
                        dateTime(now),
                        dateTime(now),
                        limit,
                        leaseToken,
                        dateTime(leaseUntil),
                        dateTime(now))
                .map(record -> new DiscoveredTarget(
                        record.get("id", Long.class),
                        record.get("intent_id", UUID.class),
                        record.get("resource_type", String.class),
                        record.get("delivery_type", String.class),
                        record.get("public_id", String.class),
                        record.get("asset_id", String.class),
                        record.get("attempts", Integer.class),
                        record.get("lease_token", UUID.class)));
    }

    @Override
    @Transactional
    public boolean markTargetDeleted(long targetId, UUID leaseToken, Instant now) {
        return execute(
                        "UPDATE media_upload_discovered_objects SET state = 'DELETED', last_error_category = NULL, "
                                + "lease_token = NULL, lease_until = NULL, updated_at = ? "
                                + "WHERE id = ? AND state = 'DELETE_PENDING' AND lease_token = ?",
                        dateTime(now),
                        targetId,
                        leaseToken)
                == 1;
    }

    @Override
    @Transactional
    public boolean retryTarget(long targetId, UUID leaseToken, String category, Instant nextAttemptAt, Instant now) {
        int updated = execute(
                "UPDATE media_upload_discovered_objects SET state = 'RETRY', last_error_category = ?, "
                        + "next_attempt_at = ?, lease_token = NULL, lease_until = NULL, updated_at = ? "
                        + "WHERE id = ? AND state = 'DELETE_PENDING' AND lease_token = ?",
                category,
                dateTime(nextAttemptAt),
                dateTime(now),
                targetId,
                leaseToken);
        if (updated == 1) {
            execute(
                    "UPDATE media_upload_intents SET next_attempt_at = LEAST(next_attempt_at, ?), version = version + 1 "
                            + "WHERE id = (SELECT intent_id FROM media_upload_discovered_objects WHERE id = ?)",
                    dateTime(nextAttemptAt),
                    targetId);
        }
        return updated == 1;
    }

    @Override
    @Transactional
    public boolean setIssuanceEnabled(boolean enabled, Instant now) {
        return updateIssuanceEnabled(enabled, now);
    }

    private boolean updateIssuanceEnabled(boolean enabled, Instant now) {
        return execute(
                        "INSERT INTO media_upload_controls(control_key, control_value, updated_at) VALUES ('issuance_enabled', ?, ?) "
                                + "ON CONFLICT(control_key) DO UPDATE SET control_value = EXCLUDED.control_value, updated_at = EXCLUDED.updated_at",
                        Boolean.toString(enabled),
                        dateTime(now))
                > 0;
    }

    @Override
    public boolean issuanceEnabled() {
        String enabled = queryForObject(
                "SELECT control_value FROM media_upload_controls WHERE control_key = 'issuance_enabled'", String.class);
        return enabled == null || Boolean.parseBoolean(enabled);
    }

    @Override
    public long cleanupBacklog() {
        Long value = queryForObject(
                "SELECT COUNT(DISTINCT i.id) FROM media_upload_intents i WHERE "
                        + "(i.state IN ('REJECTED', 'EXPIRED') OR (i.state = 'PENDING' AND i.expires_at <= CURRENT_TIMESTAMP)) "
                        + "AND i.next_attempt_at <= CURRENT_TIMESTAMP "
                        + "OR EXISTS (SELECT 1 FROM media_upload_discovered_objects d WHERE d.intent_id = i.id "
                        + "AND d.state NOT IN ('DELETED') AND d.next_attempt_at <= CURRENT_TIMESTAMP)",
                Long.class);
        return value == null ? 0 : value;
    }

    @Override
    public Instant oldestRecoveryDueAt() {
        OffsetDateTime value = queryForObject(
                "SELECT MIN(next_attempt_at) FROM media_upload_intents WHERE next_attempt_at <= CURRENT_TIMESTAMP",
                OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static MediaUploadIntent mapIntent(Record record) {
        return new MediaUploadIntent(
                record.get("id", UUID.class),
                record.get("owner_id", UUID.class),
                record.get("client_file_id", String.class),
                record.get("filename", String.class),
                record.get("declared_content_type", String.class),
                record.get("declared_size_bytes", Long.class),
                record.get("policy_version", String.class),
                record.get("provider_public_id", String.class),
                UploadIntentState.valueOf(record.get("state", String.class)),
                instant(record, "created_at"),
                instant(record, "signed_at"),
                instant(record, "expires_at"),
                record.get("media_id", UUID.class),
                record.get("source_bytes", Long.class),
                record.get("source_width", Integer.class),
                record.get("source_height", Integer.class),
                record.get("source_format", String.class),
                record.get("source_evidence", String.class),
                record.get("provider_asset_id", String.class),
                record.get("final_bytes", Long.class),
                record.get("final_width", Integer.class),
                record.get("final_height", Integer.class),
                record.get("final_format", String.class),
                record.get("final_resource_type", String.class),
                record.get("final_delivery_type", String.class),
                record.get("result_status", String.class),
                record.get("error_code", String.class),
                record.get("retry_count", Integer.class),
                instant(record, "next_attempt_at"),
                instant(record, "discovery_due_at"),
                record.get("discovery_cursor", String.class),
                record.get("discovery_resource_type", String.class),
                record.get("lease_token", UUID.class),
                instant(record, "lease_until"),
                record.get("version", Long.class),
                new com.ecommerce.media.asset.domain.MediaScope(
                        com.ecommerce.media.asset.domain.MediaScope.Type.valueOf(
                                record.get("scope_type", String.class)),
                        record.get("shop_id", UUID.class)),
                record.get("expected_resource_type", String.class),
                record.get("expected_delivery_type", String.class),
                record.get("discovery_delivery_type", String.class));
    }

    private static Instant instant(Record record, String column) {
        OffsetDateTime value = record.get(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime dateTime(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    private static String safeCategory(String category) {
        if (category == null) return "OPERATION_FAILED";
        return category.matches("[A-Z0-9_]{1,64}") ? category : "OPERATION_FAILED";
    }

    private <T> T queryForObject(String statement, Class<T> type, Object... bindings) {
        Record row = fetch(statement, bindings).stream().findFirst().orElse(null);
        return row == null ? null : row.get(0, type);
    }

    private Result<Record> fetch(String statement, Object... bindings) {
        return dsl.fetch(timestampTypedSql(statement, bindings), bindings);
    }

    private int execute(String statement, Object... bindings) {
        return dsl.execute(timestampTypedSql(statement, bindings), bindings);
    }

    private static String timestampTypedSql(String statement, Object[] bindings) {
        StringBuilder typed = new StringBuilder(statement);
        int searchFrom = 0;
        for (Object binding : bindings) {
            int placeholder = typed.indexOf("?", searchFrom);
            if (placeholder < 0) break;
            if (binding instanceof OffsetDateTime) {
                typed.replace(placeholder, placeholder + 1, "CAST(? AS TIMESTAMPTZ)");
                searchFrom = placeholder + "CAST(? AS TIMESTAMPTZ)".length();
            } else {
                searchFrom = placeholder + 1;
            }
        }
        return typed.toString();
    }

    private static <T> T translateLockTimeout(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (DataAccessException exception) {
            for (Throwable current = exception; current != null; current = current.getCause()) {
                if (current instanceof SQLException sqlException && "55P03".equals(sqlException.getSQLState())) {
                    throw new MediaPersistenceLockTimeoutException(exception);
                }
            }
            throw exception;
        }
    }
}
