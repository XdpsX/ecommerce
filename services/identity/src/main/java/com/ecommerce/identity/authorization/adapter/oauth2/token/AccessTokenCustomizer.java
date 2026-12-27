package com.ecommerce.identity.authorization.adapter.oauth2.token;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.Principal;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

import com.ecommerce.identity.admin.domain.Permission;
import com.ecommerce.identity.authorization.adapter.oauth2.client.ClientRegistrationService;
import com.ecommerce.identity.authorization.adapter.oauth2.login.AdministratorSubjectResolver;
import com.ecommerce.identity.config.IdentityProperties;

@Component
public class AccessTokenCustomizer implements OAuth2TokenCustomizer<JwtEncodingContext> {
    private final AdministratorSubjectResolver subjects;
    private final IdentityProperties properties;
    private final SessionRegistry sessionRegistry;

    public AccessTokenCustomizer(
            AdministratorSubjectResolver subjects, IdentityProperties properties, SessionRegistry sessionRegistry) {
        this.subjects = subjects;
        this.properties = properties;
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    public void customize(JwtEncodingContext context) {
        context.getJwsHeader().algorithm(SignatureAlgorithm.RS256).keyId(properties.getActiveSigningKeyId());
        String username = context.getPrincipal().getName();
        AdministratorSubjectResolver.Identity identity = subjects.resolve(username);
        context.getClaims().subject(identity.subject().toString());

        if (!OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
            if (context.getAuthorizedScopes().contains("profile")) {
                context.getClaims().claim("name", identity.displayName());
                context.getClaims().claim("preferred_username", identity.username());
            }
            SessionInformation session = context.get(SessionInformation.class);
            if (session == null) {
                session = currentSession(context);
            }
            if (session != null) {
                context.getClaims().claim("sid", sessionIdHash(session.getSessionId()));
            }
            return;
        }
        boolean storefront = ClientRegistrationService.STOREFRONT.equals(
                context.getRegisteredClient().getClientId());
        Set<String> scopes = new java.util.HashSet<>(context.getAuthorizedScopes());
        if (storefront) scopes.retainAll(ClientRegistrationService.STOREFRONT_SCOPES);
        context.getClaims()
                .claim("scope", String.join(" ", scopes.stream().sorted().toList()));
        List<String> audiences = new ArrayList<>();
        if (storefront && scopes.contains("storefront.api")) audiences.add("storefront-api");
        if (scopes.contains("ecommerce.api")) {
            audiences.add("ecommerce-api");
        }
        if (scopes.contains("identity.admin")) {
            audiences.add("identity-api");
        }
        if (scopes.contains("media.api")) {
            audiences.add("media-api");
        }
        if (!audiences.isEmpty()) {
            context.getClaims().audience(audiences);
        }
        List<String> permissions = new ArrayList<>(identity.entitlements().permissions().stream()
                .filter(permission -> audiences.contains(permission.audience()))
                .map(Permission::code)
                .sorted()
                .toList());
        List<String> roles = new ArrayList<>(identity.entitlements().roles().stream()
                .filter(role -> !storefront || "CUSTOMER".equals(role))
                .sorted()
                .toList());
        context.getClaims().claim("roles", roles);
        context.getClaims().claim("permissions", permissions);
    }

    private String sessionIdHash(String sessionId) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(sessionId.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the OIDC session identifier policy.", exception);
        }
    }

    private SessionInformation currentSession(JwtEncodingContext context) {
        List<SessionInformation> sessions =
                sessionRegistry.getAllSessions(context.getPrincipal().getPrincipal(), true);
        var authorization = context.getAuthorization();
        Object authorizationPrincipal =
                authorization == null ? null : authorization.getAttribute(Principal.class.getName());
        if (authorizationPrincipal instanceof Authentication authentication
                && authentication.getDetails() instanceof WebAuthenticationDetails details
                && details.getSessionId() != null) {
            SessionInformation matching = sessions.stream()
                    .filter(session -> details.getSessionId().equals(session.getSessionId()))
                    .findFirst()
                    .orElse(null);
            if (matching != null) return matching;
        }
        return sessions.stream()
                .max(Comparator.comparing(SessionInformation::getLastRequest))
                .orElse(null);
    }
}
