package com.ecommerce.identity.authorization.adapter.cli;

import java.io.Console;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.ecommerce.identity.authorization.adapter.oauth2.client.ClientRegistrationService;

@Component
@ConditionalOnProperty(name = "identity.command", havingValue = "add-bff-post-logout-uri")
public class AddBffPostLogoutUriCommand implements ApplicationRunner {
    private final ClientRegistrationService registration;

    public AddBffPostLogoutUriCommand(ClientRegistrationService registration) {
        this.registration = registration;
    }

    @Override
    public void run(ApplicationArguments args) {
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException("Updating the BFF logout URI requires an interactive terminal console.");
        }
        String clientId = args.containsOption("client-id")
                        && !args.getOptionValues("client-id").isEmpty()
                ? args.getOptionValues("client-id").getFirst()
                : console.readLine("Existing OAuth client ID: ");
        String callback = registration.configuredBffLogoutCallback();
        console.printf("Approved post-logout callback: %s%n", callback);
        if (clientId == null || clientId.isBlank()) {
            throw new IllegalArgumentException("An explicit OAuth client ID is required.");
        }
        if (!console.readLine("Add this exact URI to client '%s'? [y/N] ", clientId)
                .equalsIgnoreCase("y")) {
            console.printf("No changes made.%n");
            return;
        }
        boolean changed = registration.addBffPostLogoutUri(clientId);
        console.printf(changed ? "BFF post-logout URI added.%n" : "BFF post-logout URI already present.%n");
    }
}
