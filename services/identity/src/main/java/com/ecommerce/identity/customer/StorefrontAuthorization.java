package com.ecommerce.identity.customer;

import static com.ecommerce.identity.authorization.adapter.oauth2.client.ClientRegistrationService.STOREFRONT;
import static com.ecommerce.identity.authorization.adapter.oauth2.client.ClientRegistrationService.STOREFRONT_SCOPES;

import java.util.Arrays;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "identity", name = "server-enabled", havingValue = "true")
public record StorefrontAuthorization(RequestCache cache, RegisteredClientRepository clients) {
    public boolean pending(HttpServletRequest request, HttpServletResponse response) {
        // Identity's cache saves only authorization GETs, before OAuth request validation.
        SavedRequest saved = cache.getRequest(request, response);
        if (saved == null
                || !STOREFRONT.equals(single(saved, "client_id"))
                || !"code".equals(single(saved, "response_type"))
                || !"S256".equals(single(saved, "code_challenge_method"))
                || !single(saved, "code_challenge").matches("[A-Za-z0-9_-]{43}")) return false;
        var scopes = Arrays.asList(single(saved, "scope").split(" "));
        if (!scopes.contains("openid") || !scopes.contains("storefront.api") || !STOREFRONT_SCOPES.containsAll(scopes))
            return false;
        var client = clients.findByClientId(STOREFRONT);
        return client != null
                && client.getScopes().equals(STOREFRONT_SCOPES)
                && client.getRedirectUris().contains(single(saved, "redirect_uri"));
    }

    private static String single(SavedRequest saved, String key) {
        String[] values = saved.getParameterValues(key);
        return values != null && values.length == 1 ? values[0] : "";
    }
}
