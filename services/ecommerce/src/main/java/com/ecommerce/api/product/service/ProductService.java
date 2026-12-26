package com.ecommerce.api.product.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.ecommerce.api.brand.application.exception.BrandError;
import com.ecommerce.api.brand.application.service.BrandService;
import com.ecommerce.api.category.application.exception.CategoryError;
import com.ecommerce.api.category.application.service.CategoryService;
import com.ecommerce.api.product.dto.ProductBrandReference;
import com.ecommerce.api.product.dto.ProductCategoryReference;
import com.ecommerce.api.product.dto.ProductCreateRequest;
import com.ecommerce.api.product.dto.ProductListQuery;
import com.ecommerce.api.product.dto.ProductNameQuery;
import com.ecommerce.api.product.dto.ProductSummary;
import com.ecommerce.api.product.dto.ProductUpdateRequest;
import com.ecommerce.api.product.dto.ProductView;
import com.ecommerce.api.product.entity.ProductEntity;
import com.ecommerce.api.product.exception.ProductError;
import com.ecommerce.api.product.repository.ProductQueryRepository;
import com.ecommerce.api.product.repository.ProductRepository;
import com.ecommerce.api.product.repository.SkuQueryRepository;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.text.SlugSupport;
import com.ecommerce.api.shop.application.service.ShopService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductRepository products;
    private final ProductQueryRepository queries;
    private final SkuQueryRepository skuQueries;
    private final com.ecommerce.api.product.repository.ProductGalleryRepository gallery;
    private final CategoryService categories;
    private final BrandService brands;
    private final ShopService shops;
    private final PlatformTransactionManager transactionManager;
    private final Clock productClock;

    public ProductView create(UUID shopId, ProductCreateRequest input, UUID actor) {
        try {
            return writeTransaction().execute(status -> {
                products.setLocalWriteTimeouts();
                shops.ownedDetail(shopId, actor);
                categories.requireAssignable(input.categoryId());
                if (input.brandId() != null) brands.requireAssignable(input.brandId());
                Instant now = now();
                ProductEntity entity = products.saveAndFlush(ProductEntity.create(
                        UUID.randomUUID(),
                        shopId,
                        input.categoryId(),
                        input.brandId(),
                        input.name(),
                        input.slug(),
                        input.description(),
                        now,
                        actor));
                return view(entity);
            });
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        }
    }

    public ProductView update(UUID shopId, UUID productId, ProductUpdateRequest input, UUID actor) {
        try {
            return writeTransaction().execute(status -> {
                products.setLocalWriteTimeouts();
                shops.ownedDetail(shopId, actor);
                var locked = products.lockScoped(shopId, productId).orElseThrow(ProductService::notFound);
                if (locked.version() != input.expectedVersion())
                    throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
                ProductEntity product = products.refreshManaged(productId);
                if (!product.getCategoryId().equals(input.categoryId()))
                    categories.requireAssignable(input.categoryId());
                if (!java.util.Objects.equals(product.getBrandId(), input.brandId()) && input.brandId() != null)
                    brands.requireAssignable(input.brandId());
                boolean changed = product.update(
                        input.categoryId(),
                        input.brandId(),
                        input.name(),
                        input.slug(),
                        input.description(),
                        now(),
                        actor);
                if (changed) products.flush(product);
                else products.verifyNoOpVersion(product);
                return view(product);
            });
        } catch (DataIntegrityViolationException exception) {
            throw translate(exception);
        } catch (RuntimeException exception) {
            if (isOptimisticFailure(exception)) throw new BusinessException(ProductError.PRODUCT_VERSION_CONFLICT);
            throw exception;
        }
    }

    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public ProductView get(UUID shopId, UUID productId, UUID actor) {
        shops.ownedDetail(shopId, actor);
        ProductEntity product = products.findScoped(shopId, productId).orElseThrow(ProductService::notFound);
        return view(product, productClock.instant());
    }

    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public Page<ProductSummary> list(UUID shopId, ProductListQuery query, UUID actor) {
        shops.ownedDetail(shopId, actor);
        Instant asOf = productClock.instant();
        Page<ProductSummary> page = queries.findPage(shopId, query);
        var ranges = skuQueries.priceRanges(
                page.getContent().stream().map(ProductSummary::id).toList(), asOf);
        return page.map(item -> new ProductSummary(
                item.id(),
                item.shopId(),
                item.name(),
                item.slug(),
                item.publicationStatus(),
                item.category(),
                item.brand(),
                item.version(),
                item.createdAt(),
                item.createdBy(),
                item.updatedAt(),
                item.updatedBy(),
                ranges.get(item.id()),
                item.effectivelyVisible(),
                item.coverImage()));
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public String suggest(UUID shopId, ProductNameQuery query, UUID actor) {
        shops.ownedDetail(shopId, actor);
        String base = SlugSupport.base(query.name(), 200);
        if (base.isEmpty()) throw new BusinessException(com.ecommerce.api.shared.error.CommonError.VALIDATION_FAILED);
        Set<String> candidateSet = new LinkedHashSet<>(101);
        candidateSet.add(base);
        for (int suffix = 1; suffix <= 100; suffix++) {
            String number = Integer.toString(suffix);
            int available = 200 - number.length() - 1;
            candidateSet.add(SlugSupport.truncate(base, available) + "-" + number);
        }
        List<String> candidates = new ArrayList<>(candidateSet);
        List<String> existing = queries.existingSlugs(shopId, candidates);
        Set<String> taken = new HashSet<>(existing);
        return candidates.stream()
                .filter(candidate -> !taken.contains(candidate))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ProductError.PRODUCT_SLUG_SUGGESTION_UNAVAILABLE));
    }

    private TransactionTemplate writeTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setTimeout(10);
        return transaction;
    }

    private ProductView view(ProductEntity product) {
        return view(product, productClock.instant());
    }

    private ProductView view(ProductEntity product, Instant asOf) {
        var images = gallery.find(product.getId());
        var category = categories.get(product.getCategoryId());
        var brand = product.getBrandId() == null ? null : brands.get(product.getBrandId());
        return new ProductView(
                product.getId(),
                product.getShopId(),
                product.getName(),
                product.getSlug(),
                product.getDescription(),
                product.getPublicationStatus(),
                new ProductCategoryReference(
                        category.id(),
                        category.name(),
                        category.breadcrumb(),
                        com.ecommerce.api.shared.model.Status.valueOf(category.status()),
                        com.ecommerce.api.shared.model.Visibility.valueOf(category.visibility()),
                        categories.isAssignable(product.getCategoryId())),
                brand == null
                        ? null
                        : new ProductBrandReference(
                                brand.id(),
                                brand.name(),
                                com.ecommerce.api.shared.model.Status.valueOf(brand.status()),
                                com.ecommerce.api.shared.model.Visibility.valueOf(brand.visibility()),
                                brands.isAssignable(brand.id())),
                product.getVersion(),
                product.getCreatedAt(),
                product.getCreatedBy(),
                product.getUpdatedAt(),
                product.getUpdatedBy(),
                skuQueries.priceRanges(List.of(product.getId()), asOf).get(product.getId()),
                queries.effectivelyVisible(product.getShopId(), product.getId()),
                images.isEmpty() ? null : images.getFirst().image(),
                products.hasActiveCompatiblePricedSku(product.getId(), null)
                        ? List.of()
                        : List.of("NO_ACTIVE_PRICED_SKU"));
    }

    private static BusinessException translate(DataIntegrityViolationException exception) {
        String constraint = constraintName(exception);
        return switch (constraint) {
            case "products_shop_slug_unique" -> new BusinessException(ProductError.PRODUCT_SLUG_CONFLICT);
            case "products_category_fk" -> new BusinessException(CategoryError.CATEGORY_NOT_ASSIGNABLE);
            case "products_brand_fk" -> new BusinessException(BrandError.BRAND_NOT_ASSIGNABLE);
            default -> throw exception;
        };
    }

    private static String constraintName(Throwable exception) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException violation)
                return violation.getConstraintName();
        }
        return "";
    }

    private static boolean isOptimisticFailure(Throwable exception) {
        for (Throwable current = exception; current != null; current = current.getCause()) {
            if (current instanceof org.springframework.orm.ObjectOptimisticLockingFailureException
                    || current instanceof jakarta.persistence.OptimisticLockException
                    || current instanceof org.hibernate.StaleObjectStateException) return true;
        }
        return false;
    }

    private static BusinessException notFound() {
        return new BusinessException(ProductError.PRODUCT_NOT_FOUND);
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
