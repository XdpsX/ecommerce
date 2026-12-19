package com.ecommerce.media.asset.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.ecommerce.media.asset.application.exception.DirectUploadException;
import com.ecommerce.media.asset.application.exception.MediaPersistenceLockTimeoutException;
import com.ecommerce.media.asset.application.model.DirectUploadSettings;
import com.ecommerce.media.asset.application.port.DirectUploadStorage;
import com.ecommerce.media.asset.application.port.DirectUploadStorage.DiscoveredObject;
import com.ecommerce.media.asset.application.port.MediaAssetRepository;
import com.ecommerce.media.asset.application.port.MediaUploadIntentRepository;
import com.ecommerce.media.asset.application.port.MediaUploadIntentRepository.DirectTarget;
import com.ecommerce.media.asset.application.port.MediaUploadIntentRepository.DiscoveredTarget;
import com.ecommerce.media.asset.domain.AssetStatus;
import com.ecommerce.media.asset.domain.MediaUploadIntent;
import com.ecommerce.media.asset.domain.UploadIntentState;

@Service
public class MediaUploadRecoveryService {
    private static final Logger logger = LoggerFactory.getLogger(MediaUploadRecoveryService.class);
    private static final List<String> RESOURCE_TYPES = List.of("image", "raw", "video");
    private final MediaUploadIntentRepository repository;
    private final MediaAssetRepository assets;
    private final MediaUploadIntentService verifier;
    private final DirectUploadStorage storage;
    private final DirectUploadSettings settings;
    private final Clock clock;

    public MediaUploadRecoveryService(
            MediaUploadIntentRepository repository,
            MediaAssetRepository assets,
            MediaUploadIntentService verifier,
            DirectUploadStorage storage,
            DirectUploadSettings settings,
            Clock mediaClock) {
        this.repository = repository;
        this.assets = assets;
        this.verifier = verifier;
        this.storage = storage;
        this.settings = settings;
        this.clock = mediaClock;
    }

    public void runBatch() {
        Instant now = clock.instant();
        UUID lease = UUID.randomUUID();
        List<MediaUploadIntent> intents =
                repository.claimDue(now, lease, now.plus(settings.leaseDuration()), settings.reconcileBatchSize());
        int failed = 0;
        for (MediaUploadIntent intent : intents) {
            try {
                recover(intent, lease, now);
            } catch (RuntimeException exception) {
                failed++;
                logger.warn("Direct upload recovery item failed; category={}", category(exception));
                try {
                    repository.retry(
                            intent.id(),
                            lease,
                            category(exception),
                            clock.instant().plus(retryDelay(intent.retryCount())),
                            clock.instant(),
                            settings.batchDeadline());
                } catch (MediaPersistenceLockTimeoutException retryFailure) {
                    logger.warn("Could not persist recovery retry before lock timeout; lease retained");
                }
            }
        }
        if (!intents.isEmpty() || !repository.issuanceEnabled()) {
            Instant oldestDue = repository.oldestRecoveryDueAt();
            long oldestDueAgeSeconds = oldestDue == null
                    ? 0
                    : Math.max(0, Duration.between(oldestDue, now).toSeconds());
            logger.info(
                    "Direct upload recovery batch claimed={} failed={} backlog={} issuanceEnabled={} oldestDueAgeSeconds={}",
                    intents.size(),
                    failed,
                    repository.cleanupBacklog(),
                    repository.issuanceEnabled(),
                    oldestDueAgeSeconds);
        }
    }

    private void recover(MediaUploadIntent intent, UUID lease, Instant now) {
        if (intent.state() == UploadIntentState.PENDING) {
            verifier.reconcilePending(intent, lease, settings, now);
            return;
        }
        if (intent.state() == UploadIntentState.COMPLETED
                && (intent.mediaId() == null || intent.providerAssetId() == null)) {
            repository.saveDiscoveryProgress(
                    intent.id(),
                    lease,
                    "image",
                    intent.discoveryDeliveryType(),
                    null,
                    now.plus(settings.retryCap()),
                    now);
            return;
        }
        discoverAndDelete(intent, lease, now);
    }

    private void discoverAndDelete(MediaUploadIntent intent, UUID lease, Instant now) {
        String resourceType = validResourceType(intent.discoveryResourceType());
        String deliveryType = validDeliveryType(intent.discoveryDeliveryType(), intent.expectedDeliveryType());
        String cursor = intent.discoveryCursor();
        String nextType = resourceType;
        String nextDelivery = deliveryType;
        String nextCursor = cursor;
        Instant nextDue = now.plus(discoveryInterval(intent, now));
        for (int page = 0; page < settings.discoveryPagesPerClaim(); page++) {
            if (!reserveRecoveryCall(now)) {
                nextDue = nextBudgetReset(now);
                break;
            }
            var response = storage.discover(
                    intent.providerPublicId(), resourceType, deliveryType, cursor, settings.discoveryPageSize());
            List<DirectTarget> safeTargets = response.objects().stream()
                    .filter(found -> trustedExactIdentity(intent, found))
                    .filter(found -> !isReadyWinner(intent, found))
                    .map(found -> new DirectTarget(
                            found.resourceType(), found.deliveryType(), found.publicId(), found.assetId()))
                    .toList();
            repository.saveDiscoveredTargets(intent.id(), safeTargets, now);
            if (response.nextCursor() != null && !response.nextCursor().isBlank()) {
                cursor = response.nextCursor();
                nextCursor = cursor;
                nextType = resourceType;
                nextDelivery = deliveryType;
                nextDue = now;
                continue;
            }
            Identity nextIdentity = nextIdentity(intent, resourceType, deliveryType);
            if (nextIdentity != null) {
                resourceType = nextIdentity.resourceType();
                deliveryType = nextIdentity.deliveryType();
                cursor = null;
                nextType = resourceType;
                nextDelivery = deliveryType;
                nextCursor = null;
                nextDue = now;
                continue;
            }
            nextType = "image";
            nextDelivery = intent.expectedDeliveryType();
            nextCursor = null;
            nextDue = now.plus(discoveryInterval(intent, now));
            break;
        }
        repository.saveDiscoveryProgress(
                intent.id(), lease, nextType, nextDelivery, nextCursor, nextDue, clock.instant());
        deleteTargets(intent, lease, now);
    }

    private void deleteTargets(MediaUploadIntent intent, UUID leaseToken, Instant now) {
        Instant claimNow = clock.instant().plusMillis(1);
        List<DiscoveredTarget> targets = repository.claimDiscoveredTargets(
                intent.id(), leaseToken, claimNow, claimNow.plus(settings.leaseDuration()), settings.deletesPerClaim());
        for (DiscoveredTarget target : targets) {
            if (!safeStoredTarget(intent, target) || isReadyWinner(intent, target)) {
                repository.retryTarget(
                        target.id(), leaseToken, "IDENTITY_OR_WINNER_PROTECTED", now.plus(settings.retryCap()), now);
                continue;
            }
            if (!reserveRecoveryCall(clock.instant())) {
                repository.retryTarget(
                        target.id(),
                        leaseToken,
                        "PROVIDER_BUDGET_EXHAUSTED",
                        nextBudgetReset(clock.instant()),
                        clock.instant());
                continue;
            }
            try {
                storage.delete(new DiscoveredObject(
                        target.resourceType(), target.deliveryType(), target.publicId(), target.assetId()));
                repository.markTargetDeleted(target.id(), leaseToken, clock.instant());
            } catch (RuntimeException exception) {
                repository.retryTarget(
                        target.id(),
                        leaseToken,
                        category(exception),
                        clock.instant().plus(retryDelay(target.attempts())),
                        clock.instant());
            }
        }
    }

    private boolean reserveRecoveryCall(Instant now) {
        Instant hour = now.atZone(ZoneOffset.UTC)
                .withMinute(0)
                .withSecond(0)
                .withNano(0)
                .toInstant();
        return repository.reserveProviderCall(
                hour, true, settings.providerCallsPerHour(), settings.reservedRecoveryCallsPerHour());
    }

    private boolean trustedExactIdentity(MediaUploadIntent intent, DiscoveredObject found) {
        return List.of("authenticated", "upload").contains(found.deliveryType())
                && validResourceType(found.resourceType()).equals(found.resourceType())
                && found.assetId() != null
                && exactGeneratedId(intent.providerPublicId(), found.publicId());
    }

    private boolean isReadyWinner(MediaUploadIntent intent, DiscoveredObject found) {
        if (intent.state() != UploadIntentState.COMPLETED) return false;
        boolean originalWinner = intent.providerAssetId() != null
                && intent.providerPublicId().equals(found.publicId())
                && java.util.Objects.equals(intent.finalResourceType(), found.resourceType())
                && java.util.Objects.equals(intent.finalDeliveryType(), found.deliveryType())
                && intent.providerAssetId().equals(found.assetId());
        if (originalWinner || intent.mediaId() == null) return originalWinner;
        return assets.find(intent.mediaId())
                .filter(asset -> asset.status() == AssetStatus.READY)
                .filter(asset -> asset.providerPublicId().equals(found.publicId()))
                .filter(asset -> asset.expectedResourceType().equals(found.resourceType()))
                .filter(asset -> asset.expectedDeliveryType().equals(found.deliveryType()))
                .filter(asset -> asset.providerAssetId().equals(found.assetId()))
                .isPresent();
    }

    private boolean isReadyWinner(MediaUploadIntent intent, DiscoveredTarget target) {
        return isReadyWinner(
                intent,
                new DiscoveredObject(
                        target.resourceType(), target.deliveryType(), target.publicId(), target.assetId()));
    }

    private boolean safeStoredTarget(MediaUploadIntent intent, DiscoveredTarget target) {
        return RESOURCE_TYPES.contains(target.resourceType())
                && List.of("authenticated", "upload").contains(target.deliveryType())
                && target.assetId() != null
                && exactGeneratedId(intent.providerPublicId(), target.publicId());
    }

    private static boolean exactGeneratedId(String base, String candidate) {
        if (base.equals(candidate)) return true;
        if (candidate == null || !candidate.startsWith(base + ".")) return false;
        String suffix = candidate.substring(base.length() + 1);
        return !suffix.isBlank() && suffix.length() <= 32 && suffix.matches("[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)?");
    }

    private Duration discoveryInterval(MediaUploadIntent intent, Instant now) {
        Duration age = Duration.between(intent.createdAt(), now);
        return age.compareTo(Duration.ofHours(24)) < 0 ? Duration.ofHours(1) : Duration.ofDays(1);
    }

    private static String validResourceType(String value) {
        return RESOURCE_TYPES.contains(value) ? value : "image";
    }

    private static String validDeliveryType(String value, String expected) {
        return List.of("authenticated", "upload").contains(value) ? value : expected;
    }

    private static Identity nextIdentity(MediaUploadIntent intent, String resourceType, String deliveryType) {
        List<String> deliveries = List.of(
                intent.expectedDeliveryType(),
                "upload".equals(intent.expectedDeliveryType()) ? "authenticated" : "upload");
        int index = RESOURCE_TYPES.indexOf(resourceType) * deliveries.size() + deliveries.indexOf(deliveryType);
        int nextIndex = index + 1;
        if (nextIndex >= RESOURCE_TYPES.size() * deliveries.size()) return null;
        return new Identity(
                RESOURCE_TYPES.get(nextIndex / deliveries.size()), deliveries.get(nextIndex % deliveries.size()));
    }

    private record Identity(String resourceType, String deliveryType) {}

    private Duration retryDelay(int attempts) {
        long baseSeconds = Math.min(settings.retryCap().toSeconds(), 60L << Math.min(10, Math.max(0, attempts)));
        long upperSeconds = Math.min(settings.retryCap().toSeconds(), baseSeconds + Math.max(1, baseSeconds / 2));
        long delay = java.util.concurrent.ThreadLocalRandom.current()
                .nextLong(Math.max(1, baseSeconds), Math.max(baseSeconds + 1, upperSeconds + 1));
        return Duration.ofSeconds(delay);
    }

    private static Instant nextBudgetReset(Instant now) {
        return now.atZone(ZoneOffset.UTC)
                .withMinute(0)
                .withSecond(0)
                .withNano(0)
                .plusHours(1)
                .toInstant();
    }

    private static String category(RuntimeException exception) {
        if (exception instanceof DirectUploadException direct) return direct.code();
        return "RECOVERY_PROVIDER_FAILURE";
    }
}
