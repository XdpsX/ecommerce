package com.ecommerce.identity.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;

@Configuration
public class IdentitySessionConfiguration {
    @Bean
    SessionRegistry identitySessionRegistry() {
        return new SessionRegistryImpl();
    }
}
