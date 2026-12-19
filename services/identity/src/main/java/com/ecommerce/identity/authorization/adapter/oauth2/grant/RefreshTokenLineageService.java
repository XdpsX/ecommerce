package com.ecommerce.identity.authorization.adapter.oauth2.grant;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import org.jooq.DSLContext;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.stereotype.Service;

import com.ecommerce.identity.admin.application.service.AdministratorDirectory;
import com.ecommerce.identity.admin.domain.Administrator;

@Service
public class RefreshTokenLineageService {
    private final DSLContext dsl;
    private final AdministratorDirectory administrators;
    private final RegisteredClientRepository clients;

    public RefreshTokenLineageService(
            DSLContext dsl, AdministratorDirectory administrators, RegisteredClientRepository clients) {
        this.dsl = dsl;
        this.administrators = administrators;
        this.clients = clients;
    }

    public void linkInitialGrant(OAuth2Authorization authorization) {
        OAuth2Authorization.Token<OAuth2RefreshToken> refreshToken = authorization.getRefreshToken();
        if (refreshToken == null
                || !AuthorizationGrantType.AUTHORIZATION_CODE.equals(authorization.getAuthorizationGrantType())) {
            return;
        }
        Boolean alreadyLinked = dsl.fetchOne(
                        "SELECT EXISTS (SELECT 1 FROM refresh_token_families WHERE authorization_id = ?)",
                        authorization.getId())
                .get(0, Boolean.class);
        if (Boolean.TRUE.equals(alreadyLinked)) {
            return;
        }
        Administrator administrator = administrators
                .findByUsername(authorization.getPrincipalName())
                .orElseThrow(RefreshTokenLineageService::invalidGrant);
        boolean enabled = administrators.lockEnabled(administrator.id());
        if (!Boolean.TRUE.equals(enabled)) {
            throw invalidGrant();
        }
        RegisteredClient client = clients.findById(authorization.getRegisteredClientId());
        if (client == null) {
            throw new IllegalStateException("The authorization references an unknown registered client.");
        }
        OAuth2RefreshToken token = refreshToken.getToken();
        Instant issuedAt = token.getIssuedAt();
        Instant expiresAt = token.getExpiresAt();
        if (issuedAt == null || expiresAt == null) {
            throw new IllegalStateException("The initial refresh token is missing its lifetime.");
        }
        UUID familyId = UUID.randomUUID();
        String tokenDigest = digest(token.getTokenValue());
        dsl.execute(
                "INSERT INTO refresh_token_families(family_id, authorization_id, administrator_id, "
                        + "registered_client_id, status, current_expires_at) "
                        + "VALUES (?, ?, ?, ?, 'ACTIVE', CAST(? AS TIMESTAMPTZ))",
                familyId,
                authorization.getId(),
                administrator.id(),
                client.getId(),
                expiresAt);
        dsl.execute(
                "INSERT INTO refresh_token_history(token_digest, family_id, issued_at, expires_at) "
                        + "VALUES (?, ?, CAST(? AS TIMESTAMPTZ), CAST(? AS TIMESTAMPTZ))",
                tokenDigest,
                familyId,
                issuedAt,
                expiresAt);
        dsl.execute(
                "UPDATE refresh_token_families SET current_token_digest = ?, updated_at = CURRENT_TIMESTAMP "
                        + "WHERE family_id = ?",
                tokenDigest,
                familyId);
    }

    public String digest(String rawToken) {
        try {
            byte[] hashed = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available.", exception);
        }
    }

    private static OAuth2AuthenticationException invalidGrant() {
        return new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_GRANT));
    }
}
