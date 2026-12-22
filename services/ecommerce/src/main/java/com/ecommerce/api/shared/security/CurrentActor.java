package com.ecommerce.api.shared.security;

import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

public final class CurrentActor {
    private CurrentActor() {}

    public static UUID id(JwtAuthenticationToken authentication) {
        if (authentication == null || authentication.getToken().getSubject() == null) {
            throw new AccessDeniedException("Invalid actor");
        }
        try {
            return UUID.fromString(authentication.getToken().getSubject());
        } catch (IllegalArgumentException exception) {
            throw new AccessDeniedException("Invalid actor");
        }
    }
}
