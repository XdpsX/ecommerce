package com.ecommerce.api.workspace.adapter.web;

import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.workspace.WorkspaceCapabilities;

@RestController
public class WorkspaceController {
    private static final String SCOPE = "SCOPE_ecommerce.api";

    @GetMapping("/api/workspaces")
    WorkspaceCapabilities capabilities(JwtAuthenticationToken authentication) {
        Set<String> authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toUnmodifiableSet());
        boolean platform = has(authorities, "category:read")
                || has(authorities, "brand:read")
                || has(authorities, "variant-option:read")
                || has(authorities, "shop-admin:read");
        boolean delegated = authorities.contains("SCOPE_identity.admin")
                && authorities.contains("PERM_administrator:read")
                && authentication.getToken().getAudience().contains("identity-api");
        return new WorkspaceCapabilities(
                platform,
                has(authorities, "category:read"),
                has(authorities, "category:write"),
                has(authorities, "brand:read"),
                has(authorities, "brand:write"),
                has(authorities, "variant-option:read"),
                has(authorities, "variant-option:write"),
                has(authorities, "shop-admin:read"),
                has(authorities, "shop-admin:write") && delegated,
                has(authorities, "shop:read"),
                has(authorities, "shop:write"),
                has(authorities, "product:read"),
                has(authorities, "product:write"),
                has(authorities, "catalog-lookup:read"),
                media(authorities, authentication, "shop-media:read"),
                media(authorities, authentication, "shop-media:upload"),
                has(authorities, "inventory:read"),
                has(authorities, "inventory:write"),
                has(authorities, "order:read"),
                has(authorities, "order:write"),
                has(authorities, "after-sales:read"),
                has(authorities, "after-sales:write"));
    }

    private static boolean media(Set<String> authorities, JwtAuthenticationToken authentication, String permission) {
        return authorities.contains("SCOPE_media.api")
                && authorities.contains("PERM_" + permission)
                && authentication.getToken().getAudience().contains("media-api");
    }

    private static boolean has(Set<String> authorities, String permission) {
        return authorities.contains(SCOPE) && authorities.contains("PERM_" + permission);
    }
}
