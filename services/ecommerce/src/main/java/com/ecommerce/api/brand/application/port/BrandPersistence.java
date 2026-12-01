package com.ecommerce.api.brand.application.port;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandFilter;
import com.ecommerce.api.brand.application.model.BrandPageData;

public interface BrandPersistence {
    BrandPageData findPage(BrandFilter filter, int page, int size);

    Optional<BrandData> findById(UUID id);

    BrandData save(BrandData brand);

    void delete(BrandData brand);

    Set<String> findExistingSlugs(List<String> slugs);
}
