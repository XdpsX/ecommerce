package com.ecommerce.identity.authorization.adapter.oauth2.token;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;

import com.ecommerce.identity.admin.domain.Entitlements;
import com.ecommerce.identity.admin.domain.Permission;
import com.ecommerce.identity.authorization.adapter.oauth2.login.AdministratorSubjectResolver;
import com.ecommerce.identity.config.IdentityProperties;

class AccessTokenCustomizerTest {
    @Test
    void hashesTheRegisteredIdentitySessionIntoOidcIdToken() throws Exception {
        AdministratorSubjectResolver subjects = mock(AdministratorSubjectResolver.class);
        IdentityProperties properties = new IdentityProperties();
        properties.setActiveSigningKeyId("test-key");
        when(subjects.resolve("admin"))
                .thenReturn(new AdministratorSubjectResolver.Identity(
                        UUID.randomUUID(), "admin", "Admin User", new Entitlements(Set.of(), Set.of())));

        SessionRegistry sessionRegistry = mock(SessionRegistry.class);
        SessionInformation session = mock(SessionInformation.class);
        when(session.getSessionId()).thenReturn("identity-session");
        when(sessionRegistry.getAllSessions("admin", true)).thenReturn(List.of(session));

        JwtEncodingContext context = mock(JwtEncodingContext.class);
        JwsHeader.Builder header = mock(JwsHeader.Builder.class);
        when(header.algorithm(org.mockito.ArgumentMatchers.any())).thenReturn(header);
        when(header.keyId(org.mockito.ArgumentMatchers.anyString())).thenReturn(header);
        JwtClaimsSet.Builder claims = mock(JwtClaimsSet.Builder.class);
        when(context.getJwsHeader()).thenReturn(header);
        when(context.getClaims()).thenReturn(claims);
        when(context.getPrincipal()).thenReturn(new UsernamePasswordAuthenticationToken("admin", "secret"));
        when(context.getTokenType()).thenReturn(new OAuth2TokenType("id_token"));
        when(context.getAuthorizedScopes()).thenReturn(Set.of("openid", "profile"));

        new AccessTokenCustomizer(subjects, properties, sessionRegistry).customize(context);

        String hash = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256")
                        .digest("identity-session".getBytes(StandardCharsets.US_ASCII)));
        verify(claims).claim("sid", hash);
        verify(claims).claim("name", "Admin User");
        verify(claims).claim("preferred_username", "admin");
    }

    @Test
    void emitsMediaAudienceOnlyForMediaScopeAndFiltersPermissionsByAudience() {
        UUID administratorId = UUID.randomUUID();
        AdministratorSubjectResolver subjects = mock(AdministratorSubjectResolver.class);
        IdentityProperties properties = new IdentityProperties();
        properties.setActiveSigningKeyId("test-key");
        when(subjects.resolve("admin"))
                .thenReturn(new AdministratorSubjectResolver.Identity(
                        administratorId,
                        "admin",
                        "Admin User",
                        new Entitlements(
                                Set.of("SUPER_ADMIN"),
                                Set.of(
                                        new Permission("media:read", "media-api"),
                                        new Permission("administrator:read", "identity-api")))));
        JwtEncodingContext context = mock(JwtEncodingContext.class);
        JwsHeader.Builder header = mock(JwsHeader.Builder.class);
        when(header.algorithm(org.mockito.ArgumentMatchers.any())).thenReturn(header);
        when(header.keyId(org.mockito.ArgumentMatchers.anyString())).thenReturn(header);
        JwtClaimsSet.Builder claims = mock(JwtClaimsSet.Builder.class);
        when(context.getJwsHeader()).thenReturn(header);
        when(context.getClaims()).thenReturn(claims);
        when(context.getPrincipal()).thenReturn(new UsernamePasswordAuthenticationToken("admin", "secret"));
        when(context.getTokenType()).thenReturn(OAuth2TokenType.ACCESS_TOKEN);
        when(context.getRegisteredClient())
                .thenReturn(
                        mock(org.springframework.security.oauth2.server.authorization.client.RegisteredClient.class));
        when(context.getAuthorizedScopes()).thenReturn(Set.of("media.api"));

        new AccessTokenCustomizer(subjects, properties, mock(SessionRegistry.class)).customize(context);

        verify(claims).audience(List.of("media-api"));
        verify(claims).claim("scope", "media.api");
        verify(claims).claim("permissions", List.of("media:read"));
        verify(claims).claim("roles", List.of("SUPER_ADMIN"));
        verify(claims, never()).claim("name", "Admin User");
        verify(claims, never()).claim("preferred_username", "admin");
    }

    @Test
    void omitsMediaAudienceAndPermissionsWhenMediaScopeWasNotAuthorized() {
        UUID administratorId = UUID.randomUUID();
        AdministratorSubjectResolver subjects = mock(AdministratorSubjectResolver.class);
        IdentityProperties properties = new IdentityProperties();
        properties.setActiveSigningKeyId("test-key");
        when(subjects.resolve("admin"))
                .thenReturn(new AdministratorSubjectResolver.Identity(
                        administratorId,
                        "admin",
                        "Admin User",
                        new Entitlements(
                                Set.of("SUPER_ADMIN"),
                                Set.of(
                                        new Permission("media:read", "media-api"),
                                        new Permission("administrator:read", "identity-api")))));
        JwtEncodingContext context = mock(JwtEncodingContext.class);
        JwsHeader.Builder header = mock(JwsHeader.Builder.class);
        when(header.algorithm(org.mockito.ArgumentMatchers.any())).thenReturn(header);
        when(header.keyId(org.mockito.ArgumentMatchers.anyString())).thenReturn(header);
        JwtClaimsSet.Builder claims = mock(JwtClaimsSet.Builder.class);
        when(context.getJwsHeader()).thenReturn(header);
        when(context.getClaims()).thenReturn(claims);
        when(context.getPrincipal()).thenReturn(new UsernamePasswordAuthenticationToken("admin", "secret"));
        when(context.getTokenType()).thenReturn(OAuth2TokenType.ACCESS_TOKEN);
        when(context.getRegisteredClient())
                .thenReturn(
                        mock(org.springframework.security.oauth2.server.authorization.client.RegisteredClient.class));
        when(context.getAuthorizedScopes()).thenReturn(Set.of("identity.admin"));

        new AccessTokenCustomizer(subjects, properties, mock(SessionRegistry.class)).customize(context);

        verify(claims).audience(List.of("identity-api"));
        verify(claims).claim("scope", "identity.admin");
        verify(claims).claim("permissions", List.of("administrator:read"));
        verify(claims, never()).audience(List.of("identity-api", "media-api"));
    }
}
