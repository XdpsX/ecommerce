package com.ecommerce.api.shop.adapter.persistence;

import static com.ecommerce.api.generated.jooq.tables.Shops.SHOPS;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.impl.DSL;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.generated.jooq.tables.records.ShopsRecord;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shop.application.exception.ShopError;
import com.ecommerce.api.shop.application.model.ShopOwnedPageQuery;
import com.ecommerce.api.shop.application.model.ShopRegistryQuery;
import com.ecommerce.api.shop.application.model.ShopView;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class ShopRepository {
    private static final Field<String> NAME_KEY = DSL.field(
            "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC)", String.class, SHOPS.NAME);

    private final DSLContext dsl;

    public Page<ShopView> registryPage(ShopRegistryQuery query) {
        Condition where = DSL.trueCondition();
        if (query.q() != null) {
            Field<String> foldedTerm = DSL.field(
                    "normalize(casefold(normalize({0}, NFC) COLLATE pg_unicode_fast), NFC)",
                    String.class, DSL.val(query.q()));
            where = where.and(DSL.condition("position({0} IN {1}) > 0", foldedTerm, NAME_KEY)
                    .or(DSL.condition(
                            "position(lower({0}) IN lower({1})) > 0",
                            DSL.val(query.q().toLowerCase(Locale.ROOT)), SHOPS.SLUG)));
        }
        if (query.status() != null) where = where.and(SHOPS.STATUS.eq(query.status()));
        if (query.visibility() != null)
            where = where.and(SHOPS.VISIBILITY.eq(query.visibility().name()));
        long total = dsl.selectCount().from(SHOPS).where(where).fetchOne(0, Long.class);
        Field<?> order = switch (query.sortBy()) {
            case "name" -> NAME_KEY;
            case "createdAt" -> SHOPS.CREATED_AT;
            case "updatedAt" -> SHOPS.UPDATED_AT;
            default -> throw bad("sortBy");
        };
        var ordered = "asc".equals(query.sortDirection()) ? order.asc() : order.desc();
        List<ShopView> content = total == 0 || (long) query.page() * query.size() >= total
                ? List.of()
                : dsl.selectFrom(SHOPS)
                        .where(where)
                        .orderBy(ordered, SHOPS.ID.asc())
                        .limit(query.size())
                        .offset((long) query.page() * query.size())
                        .fetch(ShopRepository::view);
        return new PageImpl<>(content, PageRequest.of(query.page(), query.size()), total);
    }

    public Page<ShopView> ownerPage(UUID ownerId, ShopOwnedPageQuery query) {
        long total =
                dsl.selectCount().from(SHOPS).where(SHOPS.OWNER_ID.eq(ownerId)).fetchOne(0, Long.class);
        List<ShopView> content = total == 0 || (long) query.page() * query.size() >= total
                ? List.of()
                : dsl.selectFrom(SHOPS)
                        .where(SHOPS.OWNER_ID.eq(ownerId))
                        .orderBy(SHOPS.CREATED_AT.desc(), SHOPS.ID.asc())
                        .limit(query.size())
                        .offset((long) query.page() * query.size())
                        .fetch(ShopRepository::view);
        return new PageImpl<>(content, PageRequest.of(query.page(), query.size()), total);
    }

    public ShopView find(UUID id) {
        return dsl.selectFrom(SHOPS)
                .where(SHOPS.ID.eq(id))
                .fetchOptional()
                .map(ShopRepository::view)
                .orElseThrow(ShopRepository::notFound);
    }

    public ShopView lockOwnedForSale(UUID id, UUID ownerId) {
        return lockForSale(SHOPS.ID.eq(id).and(SHOPS.OWNER_ID.eq(ownerId)));
    }

    public ShopView lockForSale(UUID id) {
        return lockForSale(SHOPS.ID.eq(id));
    }

    private ShopView lockForSale(Condition scope) {
        return dsl.selectFrom(SHOPS)
                .where(scope)
                .forShare()
                .fetchOptional()
                .map(ShopRepository::view)
                .orElseThrow(ShopRepository::notFound);
    }

    public ShopView findOwned(UUID id, UUID ownerId) {
        return dsl.selectFrom(SHOPS)
                .where(SHOPS.ID.eq(id).and(SHOPS.OWNER_ID.eq(ownerId)))
                .fetchOptional()
                .map(ShopRepository::view)
                .orElseThrow(ShopRepository::notFound);
    }

    @Transactional
    public ShopView insert(UUID ownerId, String name, String slug, String description, UUID actor) {
        UUID id = UUID.randomUUID();
        Field<OffsetDateTime> now = DSL.field("CURRENT_TIMESTAMP", OffsetDateTime.class);
        dsl.insertInto(SHOPS)
                .set(SHOPS.ID, id)
                .set(SHOPS.OWNER_ID, ownerId)
                .set(SHOPS.NAME, name)
                .set(SHOPS.SLUG, slug)
                .set(SHOPS.DESCRIPTION, description)
                .set(SHOPS.CURRENCY, "VND")
                .set(SHOPS.STATUS, "PENDING")
                .set(SHOPS.VISIBILITY, "PRIVATE")
                .set(SHOPS.VERSION, 0L)
                .set(SHOPS.CREATED_AT, now)
                .set(SHOPS.CREATED_BY, actor)
                .set(SHOPS.UPDATED_AT, now)
                .set(SHOPS.UPDATED_BY, actor)
                .execute();
        return find(id);
    }

    @Transactional
    public ShopView update(
            UUID id,
            UUID actor,
            String name,
            String slug,
            String description,
            String visibility,
            long expectedVersion) {
        return updateScoped(id, null, actor, name, slug, description, visibility, expectedVersion);
    }

    @Transactional
    public ShopView updateOwned(
            UUID id,
            UUID ownerId,
            String name,
            String slug,
            String description,
            String visibility,
            long expectedVersion) {
        return updateScoped(id, ownerId, ownerId, name, slug, description, visibility, expectedVersion);
    }

    private ShopView updateScoped(
            UUID id,
            UUID ownerId,
            UUID actor,
            String name,
            String slug,
            String description,
            String visibility,
            long expectedVersion) {
        Condition scope = SHOPS.ID.eq(id);
        if (ownerId != null) scope = scope.and(SHOPS.OWNER_ID.eq(ownerId));
        var current = lock(scope);
        checkVersion(current, expectedVersion);
        boolean changed = !current.name().equals(name)
                || !current.slug().equals(slug)
                || !Objects.equals(current.description(), description)
                || !current.visibility().equals(visibility);
        if (!changed) return current;
        int updated = dsl.update(SHOPS)
                .set(SHOPS.NAME, name)
                .set(SHOPS.SLUG, slug)
                .set(SHOPS.DESCRIPTION, description)
                .set(SHOPS.VISIBILITY, visibility)
                .set(SHOPS.VERSION, SHOPS.VERSION.plus(1L))
                .set(SHOPS.UPDATED_AT, DSL.field("CURRENT_TIMESTAMP", OffsetDateTime.class))
                .set(SHOPS.UPDATED_BY, actor)
                .where(scope.and(SHOPS.VERSION.eq(expectedVersion)))
                .execute();
        if (updated != 1) throw versionConflict();
        return ownerId == null ? find(id) : findOwned(id, ownerId);
    }

    @Transactional
    public ShopView activate(UUID id, UUID actor, long expectedVersion) {
        var current = lock(id);
        checkVersion(current, expectedVersion);
        if (!"PENDING".equals(current.status())) {
            throw new BusinessException(ShopError.SHOP_STATE_CONFLICT, "Only a pending Shop can be activated.");
        }
        int updated = dsl.update(SHOPS)
                .set(SHOPS.STATUS, "ACTIVE")
                .set(SHOPS.VERSION, SHOPS.VERSION.plus(1L))
                .set(SHOPS.UPDATED_AT, DSL.field("CURRENT_TIMESTAMP", OffsetDateTime.class))
                .set(SHOPS.UPDATED_BY, actor)
                .where(SHOPS.ID.eq(id).and(SHOPS.VERSION.eq(expectedVersion)).and(SHOPS.STATUS.eq("PENDING")))
                .execute();
        if (updated != 1) throw versionConflict();
        return find(id);
    }

    private ShopView lock(UUID id) {
        return lock(SHOPS.ID.eq(id));
    }

    private ShopView lock(Condition scope) {
        return dsl.selectFrom(SHOPS)
                .where(scope)
                .forUpdate()
                .fetchOptional()
                .map(ShopRepository::view)
                .orElseThrow(ShopRepository::notFound);
    }

    private static void checkVersion(ShopView shop, long expected) {
        if (expected < 0 || shop.version() != expected) throw versionConflict();
    }

    private static ShopView view(ShopsRecord row) {
        return new ShopView(
                row.getId(),
                row.getOwnerId(),
                row.getName(),
                row.getSlug(),
                row.getDescription(),
                row.getCurrency(),
                row.getStatus(),
                row.getVisibility(),
                row.getVersion(),
                row.getCreatedAt().toInstant(),
                row.getCreatedBy(),
                row.getUpdatedAt().toInstant(),
                row.getUpdatedBy());
    }

    private static BusinessException notFound() {
        return new BusinessException(ShopError.SHOP_NOT_FOUND, "The Shop does not exist.");
    }

    private static BusinessException versionConflict() {
        return new BusinessException(ShopError.SHOP_VERSION_CONFLICT, "The Shop has changed.");
    }

    private static BusinessException bad(String field) {
        return new BusinessException(CommonError.BAD_REQUEST, "The Shop field is invalid: " + field + ".");
    }
}
