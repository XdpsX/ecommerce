package com.ecommerce.identity.authorization.adapter.oauth2.persistence;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.stereotype.Repository;

import com.ecommerce.identity.admin.application.service.AdministratorDirectory;

@Repository
public class RefreshTokenFamilyRepository {
    private final DSLContext dsl;
    private final AdministratorDirectory administrators;

    public RefreshTokenFamilyRepository(DSLContext dsl, AdministratorDirectory administrators) {
        this.dsl = dsl;
        this.administrators = administrators;
    }

    public Optional<Family> findByTokenDigest(String digest) {
        return dsl
                .fetch(
                        "SELECT f.family_id, f.authorization_id, f.administrator_id, f.registered_client_id, "
                                + "f.status, f.current_token_digest, f.current_expires_at "
                                + "FROM refresh_token_history h JOIN refresh_token_families f "
                                + "ON f.family_id = h.family_id WHERE h.token_digest = ?",
                        digest)
                .map(RefreshTokenFamilyRepository::family)
                .stream()
                .findFirst();
    }

    public Optional<Family> lockFamily(UUID familyId) {
        return dsl
                .fetch(
                        "SELECT family_id, authorization_id, administrator_id, registered_client_id, status, "
                                + "current_token_digest, current_expires_at FROM refresh_token_families "
                                + "WHERE family_id = ? FOR UPDATE",
                        familyId)
                .map(RefreshTokenFamilyRepository::family)
                .stream()
                .findFirst();
    }

    public Optional<Family> findByAuthorizationId(String authorizationId) {
        return dsl
                .fetch(
                        "SELECT family_id, authorization_id, administrator_id, registered_client_id, status, "
                                + "current_token_digest, current_expires_at FROM refresh_token_families "
                                + "WHERE authorization_id = ?",
                        authorizationId)
                .map(RefreshTokenFamilyRepository::family)
                .stream()
                .findFirst();
    }

    public List<UUID> activeFamilyIdsForAdministrator(UUID administratorId) {
        return dsl.fetch(
                        "SELECT family_id FROM refresh_token_families WHERE administrator_id = ? AND status = 'ACTIVE' "
                                + "ORDER BY family_id",
                        administratorId)
                .getValues(0, UUID.class);
    }

    public boolean lockAdministrator(UUID administratorId) {
        return administrators.lockEnabled(administratorId);
    }

    public Optional<History> findHistory(String digest) {
        return dsl
                .fetch(
                        "SELECT token_digest, family_id, issued_at, expires_at, consumed_at, successor_digest "
                                + "FROM refresh_token_history WHERE token_digest = ?",
                        digest)
                .map(RefreshTokenFamilyRepository::history)
                .stream()
                .findFirst();
    }

    public void rotate(
            UUID familyId, String previousDigest, String successorDigest, Instant issuedAt, Instant expiresAt) {
        int consumed = dsl.execute(
                "UPDATE refresh_token_history SET consumed_at = CAST(? AS TIMESTAMPTZ), successor_digest = ? "
                        + "WHERE token_digest = ? AND consumed_at IS NULL",
                issuedAt,
                successorDigest,
                previousDigest);
        if (consumed != 1) {
            throw new IllegalStateException("Refresh history changed while the family lock was held.");
        }
        dsl.execute(
                "INSERT INTO refresh_token_history(token_digest, family_id, issued_at, expires_at) "
                        + "VALUES (?, ?, CAST(? AS TIMESTAMPTZ), CAST(? AS TIMESTAMPTZ))",
                successorDigest,
                familyId,
                issuedAt,
                expiresAt);
        int updated = dsl.execute(
                "UPDATE refresh_token_families SET current_token_digest = ?, current_expires_at = CAST(? AS TIMESTAMPTZ), "
                        + "updated_at = CURRENT_TIMESTAMP WHERE family_id = ? AND status = 'ACTIVE'",
                successorDigest,
                expiresAt,
                familyId);
        if (updated != 1) {
            throw new IllegalStateException("Refresh family was not active during token rotation.");
        }
    }

    public void revoke(UUID familyId, Instant revokedAt, String reason) {
        int updated = dsl.execute(
                "UPDATE refresh_token_families SET status = 'REVOKED', revoked_at = CAST(? AS TIMESTAMPTZ), revoked_reason = ?, "
                        + "updated_at = CURRENT_TIMESTAMP WHERE family_id = ? AND status = 'ACTIVE'",
                revokedAt,
                reason,
                familyId);
        if (updated != 1) {
            throw new IllegalStateException("Refresh family was not active when replay revocation was applied.");
        }
    }

    public void revokeAllForAdministrator(UUID administratorId, Instant revokedAt, String reason) {
        for (UUID familyId : activeFamilyIdsForAdministrator(administratorId)) {
            Family family = lockFamily(familyId).orElse(null);
            if (family != null && "ACTIVE".equals(family.status())) {
                revoke(familyId, revokedAt, reason);
            }
        }
    }

    public void revokeForAuthorization(String authorizationId, Instant revokedAt, String reason) {
        Family initial = findByAuthorizationId(authorizationId).orElse(null);
        if (initial == null) {
            return;
        }
        lockAdministrator(initial.administratorId());
        Family family = lockFamily(initial.id()).orElse(null);
        if (family != null && "ACTIVE".equals(family.status())) {
            revoke(family.id(), revokedAt, reason);
        }
    }

    public void auditReuse(UUID administratorId) {
        administrators.auditRefreshReuse(administratorId);
    }

    private static Family family(Record row) {
        return new Family(
                row.get("family_id", UUID.class),
                row.get("authorization_id", String.class),
                row.get("administrator_id", UUID.class),
                row.get("registered_client_id", String.class),
                row.get("status", String.class),
                row.get("current_token_digest", String.class),
                instant(row.get("current_expires_at", OffsetDateTime.class)));
    }

    private static History history(Record row) {
        return new History(
                row.get("token_digest", String.class),
                row.get("family_id", UUID.class),
                instant(row.get("issued_at", OffsetDateTime.class)),
                instant(row.get("expires_at", OffsetDateTime.class)),
                instant(row.get("consumed_at", OffsetDateTime.class)),
                row.get("successor_digest", String.class));
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }

    public record Family(
            UUID id,
            String authorizationId,
            UUID administratorId,
            String registeredClientId,
            String status,
            String currentDigest,
            Instant expiresAt) {}

    public record History(
            String digest,
            UUID familyId,
            Instant issuedAt,
            Instant expiresAt,
            Instant consumedAt,
            String successorDigest) {}
}
