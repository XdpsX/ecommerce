package com.ecommerce.api.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.ecommerce.api.adapter.web.support.IdentityEcommerceFixture;
import com.nimbusds.jwt.SignedJWT;

class IdentityEcommerceFlowIT extends IdentityEcommerceFixture {
    @Test
    void realIdentityAuthorizationCodeTokenIsValidatedAndPermissionChangesApplyToNewTokens() throws Exception {
        String firstToken = authorizeAndExchange();
        var firstClaims = SignedJWT.parse(firstToken).getJWTClaimsSet();
        assertThat(firstClaims.getAudience()).contains("ecommerce-api");
        assertThat(firstClaims.getStringListClaim("permissions"))
                .contains("brand:read", "brand:write", "brand:delete", "variant-option:read", "variant-option:write")
                .noneMatch(permission -> permission.startsWith("media:"));
        mvc.perform(get("/api/test/security-probe").header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/brands").header("Authorization", "Bearer " + firstToken))
                .andExpect(status().isOk());

        try (Connection connection = DriverManager.getConnection(jdbcUrl, dbUsername, dbPassword);
                PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM role_permissions WHERE role_id = ? AND permission_id = ?")) {
            statement.setObject(1, superAdminRoleId);
            statement.setObject(2, testPermissionId);
            statement.executeUpdate();
            try (PreparedStatement brandGrant = connection.prepareStatement(
                    "DELETE FROM role_permissions WHERE role_id = ? AND permission_id = "
                            + "(SELECT id FROM permissions WHERE code = 'brand:read' AND audience = 'ecommerce-api')")) {
                brandGrant.setObject(1, superAdminRoleId);
                assertThat(brandGrant.executeUpdate()).isEqualTo(1);
            }
        }

        String nextToken = authorizeAndExchange();
        mvc.perform(get("/api/test/security-probe").header("Authorization", "Bearer " + nextToken))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/brands").header("Authorization", "Bearer " + nextToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void verifiesOwnerThroughIdentityBeforeShopProvisioningAndActivation() throws Exception {
        String missingDelegation = authorizeAndExchange();
        mvc.perform(post("/api/admin/shops")
                        .header("Authorization", "Bearer " + missingDelegation)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shopRequest(UUID.randomUUID(), "forbidden-shop", "Forbidden Shop")))
                .andExpect(status().isForbidden());

        String delegated = authorizeAndExchange("openid ecommerce.api identity.admin");
        var created = mvc.perform(post("/api/admin/shops")
                        .header("Authorization", "Bearer " + delegated)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shopRequest(shopOwnerId, "verified-shop", "Verified Shop")))
                .andExpect(status().isCreated())
                .andReturn();
        assertThat(created.getResponse().getContentAsString())
                .contains(
                        "\"ownerId\":\"" + shopOwnerId + "\"", "\"status\":\"PENDING\"", "\"visibility\":\"PRIVATE\"");

        Matcher id = Pattern.compile("\"id\":\"([^\"]+)\"")
                .matcher(created.getResponse().getContentAsString());
        assertThat(id.find()).isTrue();
        UUID shopId = UUID.fromString(id.group(1));
        mvc.perform(post("/api/admin/shops/" + shopId + "/activate")
                        .header("Authorization", "Bearer " + delegated)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":0}"))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT status FROM shops WHERE id = ?", String.class, shopId))
                .isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("SELECT version FROM shops WHERE id = ?", Long.class, shopId))
                .isEqualTo(1L);

        UUID missingOwner = UUID.randomUUID();
        mvc.perform(post("/api/admin/shops")
                        .header("Authorization", "Bearer " + delegated)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shopRequest(missingOwner, "unverified-shop", "Unverified Shop")))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM shops WHERE slug = 'unverified-shop'", Long.class))
                .isZero();

        mvc.perform(post("/api/admin/shops/" + shopId + "/activate")
                        .header("Authorization", "Bearer " + delegated)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedVersion\":1}"))
                .andExpect(status().isConflict());
    }
}
