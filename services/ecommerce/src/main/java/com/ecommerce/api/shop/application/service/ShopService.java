package com.ecommerce.api.shop.application.service;

import java.text.Normalizer;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.ecommerce.api.shop.application.exception.ShopException;
import com.ecommerce.api.shop.application.exception.ShopException.Code;
import com.ecommerce.api.shop.application.model.ShopPage;
import com.ecommerce.api.shop.application.model.ShopView;
import com.ecommerce.api.shop.application.port.OwnerEligibilityVerifier;
import com.ecommerce.api.shop.application.port.ShopPersistence;
import com.ecommerce.api.shop.application.port.ShopPersistence.NewShop;
import com.ecommerce.api.shop.application.port.ShopPersistence.RegistryQuery;
import com.ecommerce.api.shop.application.port.ShopPersistence.UpdateShop;

@Service
public class ShopService {
    private static final Pattern SLUG = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    private static final Set<String> STATUSES = Set.of("PENDING", "ACTIVE");
    private static final Set<String> VISIBILITIES = Set.of("PUBLIC", "PRIVATE");

    private final ShopPersistence shops;
    private final OwnerEligibilityVerifier ownerVerifier;

    public ShopService(ShopPersistence shops, OwnerEligibilityVerifier ownerVerifier) {
        this.shops = shops;
        this.ownerVerifier = ownerVerifier;
    }

    public ShopPage registry(
            int page, int size, String q, String status, String visibility, String sortBy, String sortDirection) {
        validatePage(page, size);
        String query = optionalQuery(q);
        validateOptional(status, STATUSES, "status");
        validateOptional(visibility, VISIBILITIES, "visibility");
        if (!Set.of("name", "createdAt", "updatedAt").contains(sortBy)
                || !Set.of("asc", "desc").contains(sortDirection)) throw invalid("sort");
        return shops.registryPage(new RegistryQuery(page, size, query, status, visibility, sortBy, sortDirection));
    }

    public ShopPage owned(UUID ownerId, int page, int size) {
        validatePage(page, size);
        return shops.ownerPage(ownerId, page, size);
    }

    public ShopView detail(UUID id) {
        return shops.find(id);
    }

    public ShopView ownedDetail(UUID id, UUID ownerId) {
        return shops.findOwned(id, ownerId);
    }

    public ShopView create(Create input, UUID actor, String token) {
        if (input == null || input.ownerId() == null) throw invalid("ownerId");
        String name = cleanName(input.name());
        String slug = explicitSlug(input.slug());
        String description = cleanDescription(input.description());
        if (input.currency() != null && !"VND".equals(input.currency())) throw invalid("currency");
        ownerVerifier.verify(input.ownerId(), token);
        return shops.insert(new NewShop(input.ownerId(), name, slug, description, actor));
    }

    public ShopView update(UUID id, Update input, UUID actor) {
        if (input == null || input.expectedVersion() < 0) throw invalid("expectedVersion");
        String name = cleanName(input.name());
        String slug = explicitSlug(input.slug());
        String description = cleanDescription(input.description());
        String visibility = requiredEnum(input.visibility(), VISIBILITIES, "visibility");
        return shops.update(id, actor, new UpdateShop(name, slug, description, visibility, input.expectedVersion()));
    }

    public ShopView activate(UUID id, long expectedVersion, UUID actor, String token) {
        if (expectedVersion < 0) throw invalid("expectedVersion");
        ShopView snapshot = shops.find(id);
        if (snapshot.version() != expectedVersion) {
            throw new ShopException(Code.SHOP_VERSION_CONFLICT, "The Shop has changed.");
        }
        if (!"PENDING".equals(snapshot.status())) {
            throw new ShopException(Code.SHOP_STATE_CONFLICT, "Only a pending Shop can be activated.");
        }
        ownerVerifier.verify(snapshot.ownerId(), token);
        return shops.activate(id, actor, expectedVersion);
    }

    public void checkAccess(UUID id, UUID ownerId) {
        shops.findOwned(id, ownerId);
    }

    private static String cleanName(String input) {
        if (input == null) throw invalid("name");
        String value = Normalizer.normalize(input.strip(), Normalizer.Form.NFC);
        int length = value.codePointCount(0, value.length());
        if (length < 1 || length > 100) throw invalid("name");
        return value;
    }

    private static String explicitSlug(String value) {
        if (value == null || value.length() > 100 || !SLUG.matcher(value).matches()) throw invalid("slug");
        return value;
    }

    private static String cleanDescription(String input) {
        if (input == null) return null;
        String value = input.strip();
        if (value.isEmpty()) return null;
        if (value.codePointCount(0, value.length()) > 4000) throw invalid("description");
        return value;
    }

    private static String optionalQuery(String input) {
        if (input == null) return null;
        String value = Normalizer.normalize(input.strip(), Normalizer.Form.NFC);
        if (value.isEmpty()) return null;
        if (value.codePointCount(0, value.length()) > 200) throw invalid("q");
        return value;
    }

    private static void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100) throw invalid("page");
    }

    private static void validateOptional(String value, Set<String> allowed, String field) {
        if (value != null && !allowed.contains(value)) throw invalid(field);
    }

    private static String requiredEnum(String value, Set<String> allowed, String field) {
        if (value == null || !allowed.contains(value)) throw invalid(field);
        return value;
    }

    private static ShopException invalid(String field) {
        return new ShopException(Code.BAD_REQUEST, "The Shop field is invalid: " + field + ".");
    }

    public record Create(UUID ownerId, String name, String slug, String description, String currency) {}

    public record Update(String name, String slug, String description, String visibility, long expectedVersion) {}

    public record Activate(long expectedVersion) {}
}
