package com.ecommerce.api.variantoption.adapter.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.ecommerce.api.variantoption.application.exception.VariantOptionException;
import com.ecommerce.api.variantoption.application.exception.VariantOptionException.Code;
import com.ecommerce.api.variantoption.application.model.VariantOptionPage;
import com.ecommerce.api.variantoption.application.model.VariantOptionSummary;
import com.ecommerce.api.variantoption.application.model.VariantOptionView;
import com.ecommerce.api.variantoption.application.model.VariantOptionView.Value;
import com.ecommerce.api.variantoption.application.port.VariantOptionPersistence;

@Repository
public class JdbcVariantOptionPersistence implements VariantOptionPersistence {
    private static final String NAME_KEY =
            "normalize(casefold(normalize(btrim(name), NFC) COLLATE pg_unicode_fast), NFC)";
    private static final RowMapper<VariantOptionView> OPTION = JdbcVariantOptionPersistence::option;
    private static final RowMapper<Value> VALUE = JdbcVariantOptionPersistence::value;
    private final JdbcTemplate jdbc;

    public JdbcVariantOptionPersistence(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public VariantOptionPage findPage(Query query) {
        String filter =
                "(CAST(? AS text) IS NULL OR POSITION(normalize(casefold(normalize(CAST(? AS text), NFC) COLLATE pg_unicode_fast), NFC) IN "
                        + "normalize(casefold(normalize(name, NFC) COLLATE pg_unicode_fast), NFC)) > 0 "
                        + "OR POSITION(lower(CAST(? AS text)) IN lower(code)) > 0) AND (CAST(? AS text) IS NULL OR status = ?)";
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM variant_options WHERE " + filter,
                Long.class,
                query.term(),
                query.term(),
                query.term(),
                query.status(),
                query.status());
        String order = switch (query.sortBy()) {
            case "code" -> "code COLLATE \"C\"";
            case "name" -> NAME_KEY + " COLLATE \"C\"";
            case "createdAt" -> "created_at";
            case "updatedAt" -> "updated_at";
            default -> throw new IllegalArgumentException("Unsupported Variant Option sort field.");
        };
        String direction = "asc".equals(query.sortDirection()) ? "ASC" : "DESC";
        long offset = (long) query.page() * query.size();
        List<VariantOptionSummary> content = offset >= count
                ? List.of()
                : jdbc.query(
                        "SELECT * FROM variant_options WHERE " + filter + " ORDER BY " + order + " " + direction
                                + ", id ASC LIMIT ? OFFSET ?",
                        (rs, row) -> new VariantOptionSummary(
                                rs.getObject("id", UUID.class),
                                rs.getString("code"),
                                rs.getString("name"),
                                rs.getString("status"),
                                rs.getLong("version"),
                                instant(rs, "created_at"),
                                rs.getObject("created_by", UUID.class),
                                instant(rs, "updated_at"),
                                rs.getObject("updated_by", UUID.class)),
                        query.term(),
                        query.term(),
                        query.term(),
                        query.status(),
                        query.status(),
                        query.size(),
                        offset);
        int pages = count == 0 ? 0 : (int) ((count + query.size() - 1) / query.size());
        return new VariantOptionPage(content, count, pages, query.page(), query.size());
    }

    @Override
    public VariantOptionView find(UUID optionId) {
        VariantOptionView root = jdbc.query("SELECT * FROM variant_options WHERE id = ?", OPTION, optionId).stream()
                .findFirst()
                .orElseThrow(JdbcVariantOptionPersistence::optionNotFound);
        List<Value> values = jdbc.query(
                "SELECT * FROM variant_option_values WHERE option_id = ? ORDER BY position, id", VALUE, optionId);
        return withValues(root, values);
    }

    @Override
    public VariantOptionView createOption(
            UUID id, String name, String code, List<String> candidates, String status, UUID actor, Instant now) {
        for (String candidate : candidates) {
            int inserted = jdbc.update(
                    "INSERT INTO variant_options(id, code, name, status, version, created_at, created_by, updated_at, updated_by) "
                            + "VALUES (?, ?, ?, ?, 0, ?, ?, ?, ?) ON CONFLICT ON CONSTRAINT variant_options_code_unique DO NOTHING",
                    id,
                    candidate,
                    name,
                    status,
                    timestamp(now),
                    actor,
                    timestamp(now),
                    actor);
            if (inserted == 1) return find(id);
        }
        throw new VariantOptionException(
                Code.VARIANT_OPTION_CODE_CONFLICT,
                code == null
                        ? "No available code could be generated. Supply an explicit code."
                        : "The Variant Option code is already in use.");
    }

    @Override
    public VariantOptionView updateOption(
            UUID id, String name, String status, long expectedVersion, UUID actor, Instant now) {
        advance(id, expectedVersion, actor, now);
        jdbc.update("UPDATE variant_options SET name = ?, status = ? WHERE id = ?", name, status, id);
        return find(id);
    }

    @Override
    public VariantOptionView createValue(
            UUID optionId,
            UUID valueId,
            String name,
            String code,
            List<String> candidates,
            String status,
            long expectedVersion,
            UUID actor,
            Instant now) {
        advance(optionId, expectedVersion, actor, now);
        Integer position = jdbc.queryForObject(
                "SELECT COALESCE(MAX(position) + 1, 0) FROM variant_option_values WHERE option_id = ?",
                Integer.class,
                optionId);
        for (String candidate : candidates) {
            int inserted = jdbc.update(
                    "INSERT INTO variant_option_values(id, option_id, code, name, status, position, created_at, created_by, updated_at, updated_by) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT ON CONSTRAINT variant_option_values_code_unique DO NOTHING",
                    valueId,
                    optionId,
                    candidate,
                    name,
                    status,
                    position,
                    timestamp(now),
                    actor,
                    timestamp(now),
                    actor);
            if (inserted == 1) return find(optionId);
        }
        throw new VariantOptionException(
                Code.VARIANT_VALUE_CODE_CONFLICT,
                code == null
                        ? "No available value code could be generated. Supply an explicit code."
                        : "The Variant Option value code is already in use.");
    }

    @Override
    public VariantOptionView updateValue(
            UUID optionId, UUID valueId, String name, String status, long expectedVersion, UUID actor, Instant now) {
        advance(optionId, expectedVersion, actor, now);
        Value current = findValue(optionId, valueId);
        if (!current.name().equals(name) || !current.status().equals(status)) {
            jdbc.update(
                    "UPDATE variant_option_values SET name = ?, status = ?, updated_at = ?, updated_by = ? WHERE id = ? AND option_id = ?",
                    name,
                    status,
                    timestamp(now),
                    actor,
                    valueId,
                    optionId);
        }
        return find(optionId);
    }

    @Override
    public VariantOptionView reorder(
            UUID optionId, List<UUID> orderedIds, long expectedVersion, UUID actor, Instant now) {
        advance(optionId, expectedVersion, actor, now);
        List<Value> values = jdbc.query(
                "SELECT * FROM variant_option_values WHERE option_id = ? ORDER BY position, id", VALUE, optionId);
        if (values.size() != orderedIds.size()
                || !values.stream()
                        .map(Value::id)
                        .collect(java.util.stream.Collectors.toSet())
                        .equals(new java.util.HashSet<>(orderedIds))) {
            throw new VariantOptionException(
                    Code.VALIDATION_FAILED, "The ordered value IDs must contain every value exactly once.");
        }
        jdbc.execute("SET CONSTRAINTS variant_option_values_position_unique DEFERRED");
        for (int i = 0; i < orderedIds.size(); i++) {
            jdbc.update(
                    "UPDATE variant_option_values SET position = ?, updated_at = ?, updated_by = ? WHERE id = ? AND option_id = ? AND position <> ?",
                    i,
                    timestamp(now),
                    actor,
                    orderedIds.get(i),
                    optionId,
                    i);
        }
        jdbc.execute("SET CONSTRAINTS variant_option_values_position_unique IMMEDIATE");
        return find(optionId);
    }

    private void advance(UUID id, long expectedVersion, UUID actor, Instant now) {
        if (jdbc.query("SELECT id FROM variant_options WHERE id = ?", (rs, row) -> rs.getObject(1), id)
                .isEmpty()) {
            throw optionNotFound();
        }
        int changed = jdbc.update(
                "UPDATE variant_options SET version = version + 1, updated_at = ?, updated_by = ? WHERE id = ? AND version = ?",
                timestamp(now),
                actor,
                id,
                expectedVersion);
        if (changed != 1)
            throw new VariantOptionException(Code.VARIANT_OPTION_VERSION_CONFLICT, "The Variant Option has changed.");
    }

    private Value findValue(UUID optionId, UUID valueId) {
        return jdbc
                .query("SELECT * FROM variant_option_values WHERE id = ? AND option_id = ?", VALUE, valueId, optionId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new VariantOptionException(
                        Code.VARIANT_VALUE_NOT_FOUND, "The Variant Option value does not exist."));
    }

    private static VariantOptionView option(ResultSet rs, int row) throws SQLException {
        return new VariantOptionView(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("status"),
                rs.getLong("version"),
                instant(rs, "created_at"),
                rs.getObject("created_by", UUID.class),
                instant(rs, "updated_at"),
                rs.getObject("updated_by", UUID.class),
                List.of());
    }

    private static Value value(ResultSet rs, int row) throws SQLException {
        return new Value(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("status"),
                rs.getInt("position"),
                instant(rs, "created_at"),
                rs.getObject("created_by", UUID.class),
                instant(rs, "updated_at"),
                rs.getObject("updated_by", UUID.class));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value.toInstant();
    }

    private static Timestamp timestamp(Instant value) {
        return Timestamp.from(value);
    }

    private static VariantOptionView withValues(VariantOptionView root, List<Value> values) {
        return new VariantOptionView(
                root.id(),
                root.code(),
                root.name(),
                root.status(),
                root.version(),
                root.createdAt(),
                root.createdBy(),
                root.updatedAt(),
                root.updatedBy(),
                values);
    }

    private static VariantOptionException optionNotFound() {
        return new VariantOptionException(Code.VARIANT_OPTION_NOT_FOUND, "The Variant Option does not exist.");
    }
}
