package com.ecommerce.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import com.ecommerce.api.shared.media.MediaMetadataTransport;

@Configuration
@EnableConfigurationProperties(MediaClientConfiguration.MediaClientProperties.class)
public class MediaClientConfiguration {
    @org.springframework.context.annotation.Bean
    MediaMetadataTransport mediaMetadataTransport(MediaClientProperties properties) {
        return new MediaMetadataTransport(properties.getUri());
    }

    @ConfigurationProperties(prefix = "media")
    public static class MediaClientProperties {
        private String uri = "http://localhost:9001";

        public String getUri() {
            return uri;
        }

        public void setUri(String uri) {
            this.uri = uri;
        }
    }
}
