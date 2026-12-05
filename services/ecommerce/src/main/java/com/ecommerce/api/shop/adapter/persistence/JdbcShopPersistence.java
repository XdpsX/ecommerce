package com.ecommerce.api.shop.adapter.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.ecommerce.api.shop.application.exception.ShopException;
import com.ecommerce.api.shop.application.exception.ShopException.Code;
import com.ecommerce.api.shop.application.model.ShopPage;
import com.ecommerce.api.shop.application.model.ShopView;
import com.ecommerce.api.shop.application.port.ShopPersistence;

@Repository
public class JdbcShopPersistence implements ShopPersistence {
    private static final String NAME_KEY = "normalize(casefold(normalize(name, NFC) COLLATE pg_unicode_fast), NFC)";
    private static final RowMapper<ShopView> SHOP = JdbcShopPersistence::map;

    private final JdbcTemplate jdbc;

    public JdbcShopPersistence(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ShopPage registryPage(RegistryQuery query) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (query.q() != null) {
            where.append(" AND (POSITION(normalize(casefold(normalize(?::text, NFC) COLLATE pg_unicode_fast), NFC) IN ")
                    .append(NAME_KEY)
                    .append(") > 0 OR POSITION(? IN lower(slug)) > 0)");
            args.add(query.q());
            args.add(query.q().toLowerCase(java.util.Locale.ROOT));
        }
        if (query.status() != null) {
            where.append(" AND status = ?");
            args.add(query.status());
        }
        if (query.visibility() != null) {
            where.append(" AND visibility = ?");
            args.add(query.visibility());
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM shops" + where, Long.class, args.toArray());
        String order = switch (query.sortBy()) {
            case "name" -> NAME_KEY;
            case "createdAt" -> "created_at";
            case "updatedAt" -> "updated_at";
            default -> throw bad("sortBy");
        };
        String direction = "asc".equals(query.sortDirection()) ? "ASC" : "DESC";
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(query.size());
        pageArgs.add((long) query.page() * query.size());
        List<ShopView> content = jdbc.query(
                "SELECT * FROM shops" + where + " ORDER BY " + order + " " + direction + ", id ASC LIMIT ? OFFSET ?",
                SHOP,
                pageArgs.toArray());
        return page(content, total, query.page(), query.size());
    }

    @Override
    public ShopPage ownerPage(UUID ownerId, int page, int size) {
        long total = jdbc.queryForObject("SELECT count(*) FROM shops WHERE owner_id = ?", Long.class, ownerId);
        List<ShopView> content = jdbc.query(
                "SELECT * FROM shops WHERE owner_id = ? ORDER BY created_at DESC, id ASC LIMIT ? OFFSET ?",
                SHOP,
                ownerId,
                size,
                (long) page * size);
        return page(content, total, page, size);
    }

    @Override
    public ShopView find(UUID id) {
        return jdbc.query("SELECT * FROM shops WHERE id = ?", SHOP, id).stream()
                .findFirst()
                .orElseThrow(JdbcShopPersistence::notFound);
    }

    @Override
    public ShopView findOwned(UUID id, UUID ownerId) {
        return jdbc.query("SELECT * FROM shops WHERE id = ? AND owner_id = ?", SHOP, id, ownerId).stream()
                .findFirst()
                .orElseThrow(JdbcShopPersistence::notFound);
    }

    @Override
    @Transactional
    public ShopView insert(NewShop shop) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO shops(id, owner_id, name, slug, description, currency, status, visibility, version, "
                        + "created_at, created_by, updated_at, updated_by) "
                        + "VALUES (?, ?, ?, ?, ?, 'VND', 'PENDING', 'PRIVATE', 0, CURRENT_TIMESTAMP, ?, CURRENT_TIMESTAMP, ?)",
                id,
                shop.ownerId(),
                shop.name(),
                shop.slug(),
                shop.description(),
                shop.actor(),
                shop.actor());
        return find(id);
    }

    @Override
    @Transactional
    public ShopView update(UUID id, UUID actor, UpdateShop update) {
        ShopView current = lock(id);
        checkVersion(current, update.expectedVersion());
        boolean changed = !current.name().equals(update.name())
                || !current.slug().equals(update.slug())
                || !java.util.Objects.equals(current.description(), update.description())
                || !current.visibility().equals(update.visibility());
        if (!changed) return current;
        jdbc.update(
                "UPDATE shops SET name = ?, slug = ?, description = ?, visibility = ?, version = version + 1, "
                        + "updated_at = CURRENT_TIMESTAMP, updated_by = ? WHERE id = ? AND version = ?",
                update.name(),
                update.slug(),
                update.description(),
                update.visibility(),
                actor,
                id,
                update.expectedVersion());
        return find(id);
    }

    @Override
    @Transactional
    public ShopView activate(UUID id, UUID actor, long expectedVersion) {
        ShopView current = lock(id);
        checkVersion(current, expectedVersion);
        if (!"PENDING".equals(current.status())) {
            throw new ShopException(Code.SHOP_STATE_CONFLICT, "Only a pending Shop can be activated.");
        }
        jdbc.update(
                "UPDATE shops SET status = 'ACTIVE', version = version + 1, updated_at = CURRENT_TIMESTAMP, "
                        + "updated_by = ? WHERE id = ? AND version = ?",
                actor,
                id,
                expectedVersion);
        return find(id);
    }

    @Transactional(readOnly = true)
    public ShopView activationSnapshot(UUID id) {
        return find(id);
    }

    private ShopView lock(UUID id) {
        return jdbc.query("SELECT * FROM shops WHERE id = ? FOR UPDATE", SHOP, id).stream()
                .findFirst()
                .orElseThrow(JdbcShopPersistence::notFound);
    }

    private static void checkVersion(ShopView shop, long expected) {
        if (expected < 0 || shop.version() != expected) {
            throw new ShopException(Code.SHOP_VERSION_CONFLICT, "The Shop has changed.");
        }
    }

    private static ShopPage page(List<ShopView> content, long total, int page, int size) {
        int pages = total == 0 ? 0 : (int) ((total + size - 1) / size);
        return new ShopPage(content, total, pages, page, size);
    }

    private static ShopView map(ResultSet rs, int row) throws SQLException {
        return new ShopView(
                rs.getObject("id", UUID.class),
                rs.getObject("owner_id", UUID.class),
                rs.getString("name"),
                rs.getString("slug"),
                rs.getString("description"),
                rs.getString("currency"),
                rs.getString("status"),
                rs.getString("visibility"),
                rs.getLong("version"),
                instant(rs, "created_at"),
                rs.getObject("created_by", UUID.class),
                instant(rs, "updated_at"),
                rs.getObject("updated_by", UUID.class));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return Optional.ofNullable(rs.getTimestamp(column))
                .map(Timestamp::toInstant)
                .orElse(null);
    }

    private static ShopException notFound() {
        return new ShopException(Code.SHOP_NOT_FOUND, "The Shop does not exist.");
    }

    private static ShopException bad(String field) {
        return new ShopException(Code.BAD_REQUEST, "The Shop field is invalid: " + field + ".");
    }
}
