package com.ecommerce.backoffice.config;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.IdTokenClaimNames;

/** Local-only split between browser-visible Identity URLs and container back-channel URLs. */
@Configuration(proxyBeanMethods = false)
@Profile("local-container")
class LocalContainerOAuthConfiguration {
    @Bean
    InMemoryReactiveClientRegistrationRepository localContainerRegistrations(
            @Value("${spring.security.oauth2.client.provider.identity.issuer-uri}") String issuer,
            @Value("${BFF_IDENTITY_INTERNAL_URI:${spring.security.oauth2.client.provider.identity.issuer-uri}}")
                    String internalUri,
            @Value("${bff.public-origin}") String publicOrigin,
            @Value("${spring.security.oauth2.client.registration.identity.client-id}") String clientId,
            @Value("${spring.security.oauth2.client.registration.identity.client-secret}") String clientSecret,
            @Value("${spring.security.oauth2.client.registration.identity.scope}") String[] scopes) {
        var registration = ClientRegistration.withRegistrationId("identity")
                .clientId(clientId)
                .clientSecret(clientSecret)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(publicOrigin + "/login/oauth2/code/identity")
                .scope(scopes)
                .issuerUri(issuer)
                .authorizationUri(issuer + "/oauth2/authorize")
                .tokenUri(internalUri + "/oauth2/token")
                .jwkSetUri(internalUri + "/oauth2/jwks")
                .userInfoUri(internalUri + "/userinfo")
                .userNameAttributeName(IdTokenClaimNames.SUB)
                .providerConfigurationMetadata(Map.of("end_session_endpoint", issuer + "/connect/logout"))
                .clientName("Identity")
                .build();
        return new InMemoryReactiveClientRegistrationRepository(registration);
    }
}
