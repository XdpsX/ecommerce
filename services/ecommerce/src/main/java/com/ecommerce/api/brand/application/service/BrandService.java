package com.ecommerce.api.brand.application.service;

import java.text.Normalizer;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.brand.application.exception.BrandException;
import com.ecommerce.api.brand.application.model.BrandData;
import com.ecommerce.api.brand.application.model.BrandFilter;
import com.ecommerce.api.brand.application.model.BrandPageData;
import com.ecommerce.api.brand.application.model.BrandView;
import com.ecommerce.api.brand.application.port.BrandPersistence;
import com.ecommerce.api.brand.domain.service.BrandSlugPolicy;

@Service
@Transactional
public class BrandService {
    private static final int MAX_NAME_LENGTH = 100;
    private static final int MAX_DESCRIPTION_LENGTH = 4000;
    private final BrandPersistence brands;

    public BrandService(BrandPersistence brands) {
        this.brands = brands;
    }

    public BrandView create(Create input, UUID actor) {
        String name = cleanName(input.name());
        String slug = createSlug(input.slug(), name);
        String description = cleanDescription(input.description());
        String status = enumValue(input.status(), "INACTIVE", Set.of("ACTIVE", "INACTIVE"));
        String visibility = enumValue(input.visibility(), "PRIVATE", Set.of("PUBLIC", "PRIVATE"));
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        BrandData saved = brands.save(BrandData.create(
                UUID.randomUUID(), name, slug, description, input.logoAssetId(), status, visibility, now, actor));
        return view(saved);
    }

    @Transactional(readOnly = true)
    public Page<BrandView> list(Query query) {
        validatePage(query.page(), query.size());
        String term = cleanQuery(query.q());
        String status = optionalEnum(query.status(), Set.of("ACTIVE", "INACTIVE"), "status");
        String visibility = optionalEnum(query.visibility(), Set.of("PUBLIC", "PRIVATE"), "visibility");
        String sortBy = query.sortBy() == null ? "createdAt" : query.sortBy();
        String direction = query.sortDirection() == null ? "desc" : query.sortDirection();
        if (!Set.of("name", "createdAt", "updatedAt").contains(sortBy)) throw invalid("sortBy");
        if (!Set.of("asc", "desc").contains(direction)) throw invalid("sortDirection");
        BrandPageData result = brands.findPage(
                new BrandFilter(term, status, visibility, sortBy, direction), query.page(), query.size());
        List<BrandView> content =
                result.content().stream().map(BrandService::view).toList();
        return new PageImpl<>(content, PageRequest.of(query.page(), query.size()), result.totalElements());
    }

    @Transactional(readOnly = true)
    public BrandView get(UUID id) {
        return brands.findById(id).map(BrandService::view).orElseThrow(BrandService::notFound);
    }

    @Transactional(readOnly = true)
    public String suggest(String rawName) {
        String name = cleanName(rawName);
        String base = BrandSlugPolicy.base(name);
        if (base.isEmpty()) throw invalid("name");
        List<String> candidates = BrandSlugPolicy.candidates(base);
        Set<String> existing = brands.findExistingSlugs(candidates);
        return candidates.stream()
                .filter(candidate -> !existing.contains(candidate))
                .findFirst()
                .orElseThrow(() -> new BrandException(
                        BrandException.Kind.BRAND_SLUG_SUGGESTION_UNAVAILABLE,
                        "No Brand slug suggestion is currently available."));
    }

    public BrandView update(UUID id, Update input, UUID actor) {
        BrandData current = brands.findById(id).orElseThrow(BrandService::notFound);
        checkVersion(current, input.expectedVersion());
        String name = cleanName(input.name());
        String slug = cleanUpdateSlug(input.slug());
        String description = cleanDescription(input.description());
        String status = enumValue(input.status(), null, Set.of("ACTIVE", "INACTIVE"));
        String visibility = enumValue(input.visibility(), null, Set.of("PUBLIC", "PRIVATE"));
        UUID logo = logo(current.logoAssetId(), input.logoAction(), input.logoAssetId());
        BrandData changed = new BrandData(
                current.id(),
                name,
                slug,
                description,
                logo,
                status,
                visibility,
                current.version(),
                current.createdAt(),
                current.createdBy(),
                Instant.now().truncatedTo(ChronoUnit.MICROS),
                actor);
        return view(brands.save(changed));
    }

    public void delete(UUID id, long expectedVersion) {
        BrandData current = brands.findById(id).orElseThrow(BrandService::notFound);
        checkVersion(current, expectedVersion);
        brands.delete(current);
    }

    private static UUID logo(UUID current, String requestedAction, UUID requestedAsset) {
        String action = requestedAction == null ? "KEEP" : requestedAction;
        return switch (action) {
            case "KEEP" -> {
                if (requestedAsset != null) throw invalid("logoAssetId");
                yield current;
            }
            case "REMOVE" -> {
                if (requestedAsset != null) throw invalid("logoAssetId");
                yield null;
            }
            case "SET" -> {
                if (requestedAsset == null) throw invalid("logoAssetId");
                yield requestedAsset;
            }
            default -> throw invalid("logoAction");
        };
    }

    private static String cleanName(String value) {
        if (value == null) throw invalid("name");
        String result = Normalizer.normalize(value.trim(), Normalizer.Form.NFC);
        int length = result.codePointCount(0, result.length());
        if (length < 1 || length > MAX_NAME_LENGTH) throw invalid("name");
        return result;
    }

    private static String cleanDescription(String value) {
        if (value == null) return null;
        String result = value.trim();
        if (result.isEmpty()) return null;
        if (result.codePointCount(0, result.length()) > MAX_DESCRIPTION_LENGTH) throw invalid("description");
        return result;
    }

    private static String cleanQuery(String value) {
        if (value == null) return null;
        String result = value.trim();
        if (result.isEmpty()) return null;
        if (result.codePointCount(0, result.length()) > 200) throw invalid("q");
        return Normalizer.normalize(result, Normalizer.Form.NFC);
    }

    private static String createSlug(String value, String name) {
        String slug = value == null || value.isBlank() ? BrandSlugPolicy.base(name) : value.trim();
        if (!BrandSlugPolicy.valid(slug)) throw invalid("slug");
        return slug;
    }

    private static String cleanUpdateSlug(String value) {
        if (value == null) throw invalid("slug");
        String slug = value.trim();
        if (!BrandSlugPolicy.valid(slug)) throw invalid("slug");
        return slug;
    }

    private static String enumValue(String value, String fallback, Set<String> allowed) {
        String result = value == null ? fallback : value;
        if (result == null || !allowed.contains(result)) throw invalid("enum");
        return result;
    }

    private static String optionalEnum(String value, Set<String> allowed, String field) {
        if (value == null) return null;
        if (!allowed.contains(value)) throw invalid(field);
        return value;
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw invalid("page");
    }

    private static void checkVersion(BrandData brand, long expected) {
        if (expected < 0 || !Objects.equals(brand.version(), expected)) {
            throw new BrandException(BrandException.Kind.BRAND_VERSION_CONFLICT, "The Brand has changed.");
        }
    }

    private static BrandView view(BrandData data) {
        return new BrandView(
                data.id(),
                data.name(),
                data.slug(),
                data.description(),
                data.logoAssetId(),
                data.status(),
                data.visibility(),
                "ACTIVE".equals(data.status()) && "PUBLIC".equals(data.visibility()),
                data.version(),
                data.createdAt(),
                data.createdBy(),
                data.updatedAt(),
                data.updatedBy());
    }

    private static BrandException notFound() {
        return new BrandException(BrandException.Kind.BRAND_NOT_FOUND, "The Brand does not exist.");
    }

    private static BrandException invalid(String field) {
        return new BrandException(BrandException.Kind.BAD_REQUEST, "The Brand field is invalid: " + field + ".");
    }

    public record Create(
            String name, String slug, String description, UUID logoAssetId, String status, String visibility) {}

    public record Update(
            String name,
            String slug,
            String description,
            String logoAction,
            UUID logoAssetId,
            String status,
            String visibility,
            long expectedVersion) {}

    public record Query(
            int page, int size, String q, String status, String visibility, String sortBy, String sortDirection) {}
}
