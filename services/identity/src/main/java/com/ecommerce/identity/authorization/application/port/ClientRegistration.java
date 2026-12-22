package com.ecommerce.identity.authorization.application.port;

public interface ClientRegistration {
    boolean register(char[] rawSecret);

    boolean addMediaScope(String clientId);

    boolean addIdentityAdminScope(String clientId);

    boolean addBffPostLogoutUri(String clientId);
}
