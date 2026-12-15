package com.ecommerce.api.brand.application.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.brand.adapter.persistence.BrandJpaRepository;
import com.ecommerce.api.brand.adapter.persistence.BrandQueryRepository;
import com.ecommerce.api.brand.application.exception.BrandError;
import com.ecommerce.api.brand.application.model.BrandCreateRequest;
import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandListQuery;
import com.ecommerce.api.brand.application.model.BrandNameQuery;
import com.ecommerce.api.brand.application.model.BrandUpdateRequest;
import com.ecommerce.api.brand.application.model.BrandView;
import com.ecommerce.api.brand.domain.service.BrandSlugPolicy;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;

import lombok.RequiredArgsConstructor;

@Service
@Transactional
@RequiredArgsConstructor
public class BrandService {
    private final BrandJpaRepository brands;
    private final BrandQueryRepository queries;

    public BrandView create(BrandCreateRequest input, UUID actor) {
        String slug = input.slug() == null ? BrandSlugPolicy.base(input.name()) : input.slug();
        if (slug.isEmpty()) {
            throw new BusinessException(CommonError.BAD_REQUEST, "The Brand field is invalid: slug.");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        BrandData saved = brands.save(BrandData.create(
                UUID.randomUUID(),
                input.name(),
                slug,
                input.description(),
                input.logoAssetId(),
                input.status().name(),
                input.visibility().name(),
                now,
                actor));
        return BrandView.from(saved);
    }

    @Transactional(readOnly = true)
    public Page<BrandView> list(BrandListQuery query) {
        return queries.findPage(query).map(BrandView::from);
    }

    @Transactional(readOnly = true)
    public BrandView get(UUID id) {
        return brands.findById(id)
                .map(BrandView::from)
                .orElseThrow(() -> new BusinessException(BrandError.BRAND_NOT_FOUND));
    }

    @Transactional(readOnly = true)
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

    public BrandView update(UUID id, BrandUpdateRequest input, UUID actor) {
        BrandData current = brands.findById(id).orElseThrow(() -> new BusinessException(BrandError.BRAND_NOT_FOUND));
        current.requireVersion(input.expectedVersion());
        UUID logo = input.logoAction().apply(current.logoAssetId(), input.logoAssetId());
        BrandData changed = new BrandData(
                current.id(),
                input.name(),
                input.slug(),
                input.description(),
                logo,
                input.status().name(),
                input.visibility().name(),
                current.version(),
                current.createdAt(),
                current.createdBy(),
                Instant.now().truncatedTo(ChronoUnit.MICROS),
                actor);
        return BrandView.from(brands.save(changed));
    }

    public void delete(UUID id, long expectedVersion) {
        BrandData current = brands.findById(id).orElseThrow(() -> new BusinessException(BrandError.BRAND_NOT_FOUND));
        current.requireVersion(expectedVersion);
        brands.delete(current);
    }
}
