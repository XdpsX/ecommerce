package com.ecommerce.api.brand.application.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.brand.adapter.http.BrandMediaClient;
import com.ecommerce.api.brand.adapter.persistence.BrandJpaRepository;
import com.ecommerce.api.brand.adapter.persistence.BrandQueryRepository;
import com.ecommerce.api.brand.application.exception.BrandError;
import com.ecommerce.api.brand.application.model.BrandCreateRequest;
import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandListQuery;
import com.ecommerce.api.brand.application.model.BrandLookupItem;
import com.ecommerce.api.brand.application.model.BrandLookupQuery;
import com.ecommerce.api.brand.application.model.BrandNameQuery;
import com.ecommerce.api.brand.application.model.BrandUpdateRequest;
import com.ecommerce.api.brand.application.model.BrandView;
import com.ecommerce.api.brand.domain.service.BrandSlugPolicy;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shared.model.PublicMediaImage;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class BrandService {
    private final BrandJpaRepository brands;
    private final BrandQueryRepository queries;
    private final BrandMediaClient mediaClient;
    private final PlatformTransactionManager transactionManager;
    private final ShopService shops;

    public BrandView create(BrandCreateRequest input, UUID actor) {
        return create(input, actor, null);
    }

    public BrandView create(BrandCreateRequest input, UUID actor, String bearerToken) {
        String slug = input.slug() == null ? BrandSlugPolicy.base(input.name()) : input.slug();
        if (slug.isEmpty()) {
            throw new BusinessException(CommonError.BAD_REQUEST, "The Brand field is invalid: slug.");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        PublicMediaImage image = input.logoAssetId() == null
                ? null
                : mediaClient.requirePlatformReadyImage(input.logoAssetId(), bearerToken);
        BrandData data = BrandData.create(
                        UUID.randomUUID(),
                        input.name(),
                        slug,
                        input.description(),
                        input.logoAssetId(),
                        input.status().name(),
                        input.visibility().name(),
                        now,
                        actor)
                .withLogo(image);
        BrandData saved = new TransactionTemplate(transactionManager).execute(status -> brands.save(data));
        return BrandView.from(saved);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Page<BrandView> list(BrandListQuery query) {
        return queries.findPage(query).map(BrandView::from);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Page<BrandLookupItem> lookup(UUID shopId, UUID actorId, BrandLookupQuery query) {
        shops.ownedDetail(shopId, actorId);
        return queries.findAssignablePage(query);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireAssignable(UUID brandId) {
        queries.setLocalWriteTimeouts();
        if (!queries.lockAssignable(brandId)) {
            throw new BusinessException(BrandError.BRAND_NOT_ASSIGNABLE);
        }
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isAssignable(UUID brandId) {
        return queries.isAssignable(brandId);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public BrandView get(UUID id) {
        return brands.findById(id)
                .map(BrandView::from)
                .orElseThrow(() -> new BusinessException(BrandError.BRAND_NOT_FOUND));
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public String suggest(BrandNameQuery query) {
        String base = BrandSlugPolicy.base(query.name());
        if (base.isEmpty()) throw new BusinessException(CommonError.BAD_REQUEST, "The Brand field is invalid: name.");
        List<String> candidates = BrandSlugPolicy.candidates(base);
        Set<String> existing = queries.findExistingSlugs(candidates);
        return candidates.stream()
                .filter(candidate -> !existing.contains(candidate))
                .findFirst()
                .orElseThrow(() -> new BusinessException(BrandError.BRAND_SLUG_SUGGESTION_UNAVAILABLE));
    }

    public BrandView update(UUID id, BrandUpdateRequest input, UUID actor, String bearerToken) {
        BrandData current = brands.findById(id).orElseThrow(() -> new BusinessException(BrandError.BRAND_NOT_FOUND));
        current.requireVersion(input.expectedVersion());
        UUID logo = input.logoAction().apply(current.logoAssetId(), input.logoAssetId());
        PublicMediaImage image = input.logoAction() == com.ecommerce.api.brand.application.model.BrandLogoAction.SET
                        && !java.util.Objects.equals(logo, current.logoAssetId())
                ? mediaClient.requirePlatformReadyImage(logo, bearerToken)
                : null;
        String logoUrl = image == null ? current.logoUrl() : image.url();
        String thumbnailUrl = image == null ? current.logoThumbnailUrl() : image.thumbnailUrl();
        String previewUrl = image == null ? current.logoPreviewUrl() : image.previewUrl();
        if (input.logoAction() == com.ecommerce.api.brand.application.model.BrandLogoAction.REMOVE) {
            logoUrl = null;
            thumbnailUrl = null;
            previewUrl = null;
        }
        final String canonicalUrl = logoUrl;
        final String canonicalThumbnail = thumbnailUrl;
        final String canonicalPreview = previewUrl;
        BrandData saved = new TransactionTemplate(transactionManager).execute(status -> {
            queries.setLocalWriteTimeouts();
            BrandData latest = brands.findById(id).orElseThrow(() -> new BusinessException(BrandError.BRAND_NOT_FOUND));
            latest.requireVersion(input.expectedVersion());
            BrandData changed = new BrandData(
                    latest.id(),
                    input.name(),
                    input.slug(),
                    input.description(),
                    logo,
                    input.status().name(),
                    input.visibility().name(),
                    latest.version(),
                    latest.createdAt(),
                    latest.createdBy(),
                    Instant.now().truncatedTo(ChronoUnit.MICROS),
                    actor,
                    canonicalUrl,
                    canonicalThumbnail,
                    canonicalPreview);
            return brands.save(changed);
        });
        return BrandView.from(saved);
    }

    public BrandView update(UUID id, BrandUpdateRequest input, UUID actor) {
        return update(id, input, actor, null);
    }

    public void delete(UUID id, long expectedVersion) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            queries.setLocalWriteTimeouts();
            BrandData current =
                    brands.findById(id).orElseThrow(() -> new BusinessException(BrandError.BRAND_NOT_FOUND));
            current.requireVersion(expectedVersion);
            if (queries.isReferencedByProduct(id)) throw new BusinessException(BrandError.BRAND_IN_USE);
            brands.delete(current);
        });
    }
}
