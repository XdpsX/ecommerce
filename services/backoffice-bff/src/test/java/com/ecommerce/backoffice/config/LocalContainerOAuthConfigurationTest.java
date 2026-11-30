package com.ecommerce.backoffice.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LocalContainerOAuthConfigurationTest {
    @Test
    void preservesPublicIssuerAndBrowserRedirectsWhileUsingPrivateBackChannel() {
        var registration = new LocalContainerOAuthConfiguration()
                .localContainerRegistrations(
                        "http://localhost:9000",
                        "http://identity:9000",
                        "http://localhost:3000",
                        "backoffice-bff",
                        "test-secret",
                        new String[] {"openid", "profile", "ecommerce.api", "media.api"})
                .findByRegistrationId("identity")
                .block();
        assertThat(registration).isNotNull();
        assertThat(registration.getRedirectUri()).isEqualTo("http://localhost:3000/login/oauth2/code/identity");
        assertThat(registration.getScopes())
                .containsExactlyInAnyOrder("openid", "profile", "ecommerce.api", "media.api");
        var provider = registration.getProviderDetails();
        assertThat(provider.getIssuerUri()).isEqualTo("http://localhost:9000");
        assertThat(provider.getAuthorizationUri()).isEqualTo("http://localhost:9000/oauth2/authorize");
        assertThat(provider.getTokenUri()).isEqualTo("http://identity:9000/oauth2/token");
        assertThat(provider.getJwkSetUri()).isEqualTo("http://identity:9000/oauth2/jwks");
        assertThat(provider.getUserInfoEndpoint().getUri()).isEqualTo("http://identity:9000/userinfo");
        assertThat(provider.getConfigurationMetadata())
                .containsEntry("end_session_endpoint", "http://localhost:9000/connect/logout");
    }

    @Test
    void doesNotAddMediaScopeWhenItWasNotConfigured() {
        var registration = new LocalContainerOAuthConfiguration()
                .localContainerRegistrations(
                        "http://localhost:9000",
                        "http://identity:9000",
                        "http://localhost:3000",
                        "backoffice-bff",
                        "test-secret",
                        new String[] {"openid", "profile", "ecommerce.api"})
                .findByRegistrationId("identity")
                .block();
        assertThat(registration).isNotNull();
        assertThat(registration.getScopes()).containsExactlyInAnyOrder("openid", "profile", "ecommerce.api");
    }
}
