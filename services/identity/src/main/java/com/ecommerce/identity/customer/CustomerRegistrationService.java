package com.ecommerce.identity.customer;

import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.ecommerce.identity.admin.application.exception.AdministratorException;
import com.ecommerce.identity.admin.application.service.CredentialRules;

@Service
public class CustomerRegistrationService {
    private final Semaphore hashes = new Semaphore(4);
    private final PasswordEncoder encoder;
    private final CustomerRegistrationRepository accounts;

    CustomerRegistrationService(PasswordEncoder encoder, CustomerRegistrationRepository accounts) {
        this.encoder = encoder;
        this.accounts = accounts;
    }

    public UUID register(String username, String displayName, String password) {
        String name = CredentialRules.normalizeUsername(username);
        String display = CredentialRules.normalizeDisplayName(
                displayName == null ? CredentialRules.displayNameFallback(name) : displayName);
        CredentialRules.validatePassword(password);
        if (name.length() > 190 || name.indexOf(0) >= 0 || display.indexOf(0) >= 0) {
            throw new AdministratorException("Invalid account details.");
        }
        if (!hashes.tryAcquire()) throw new RejectedExecutionException();
        String hash;
        try {
            hash = encoder.encode(password);
        } finally {
            hashes.release();
        }
        return accounts.insert(name, display, hash);
    }
}
