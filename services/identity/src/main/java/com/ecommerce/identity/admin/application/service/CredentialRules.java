package com.ecommerce.identity.admin.application.service;

import com.ecommerce.identity.admin.application.exception.AdministratorException;

public final class CredentialRules {
    private CredentialRules() {}

    public static String normalizeUsername(String username) {
        if (username == null || username.isBlank() || username.trim().length() > 190) {
            throw new AdministratorException("Username must contain between 1 and 190 characters.");
        }
        return username.trim().toLowerCase(java.util.Locale.ROOT);
    }

    public static void validatePassword(String rawPassword) {
        if (rawPassword == null
                || rawPassword.length() < 12
                || rawPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new AdministratorException(
                    "Password must contain at least 12 characters and at most 72 UTF-8 bytes.");
        }
    }

    public static String normalizeDisplayName(String displayName) {
        String normalized = displayName == null ? "" : displayName.strip();
        int length = normalized.codePointCount(0, normalized.length());
        if (length < 1 || length > 100) {
            throw new AdministratorException("Display name must contain between 1 and 100 characters.");
        }
        return normalized;
    }

    public static String displayNameFallback(String normalizedUsername) {
        int length = normalizedUsername.codePointCount(0, normalizedUsername.length());
        if (length <= 100) {
            return normalizedUsername;
        }
        return normalizedUsername.substring(0, normalizedUsername.offsetByCodePoints(0, 100));
    }
}
