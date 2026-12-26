package com.ecommerce.api.shared.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;

class PublicMediaImageTest {
    @Test
    void preservesPlatformScopeChecksAndSharesDeliveryValidationWithShopParser() {
        UUID media = UUID.randomUUID();
        UUID shop = UUID.randomUUID();
        JsonMapper json = JsonMapper.builder().build();
        String platform = """
                {"id":"%s","shopId":null,"scope":"PLATFORM","status":"READY","image":{
                "id":"%s","url":"https://res.cloudinary.com/test/image/upload/image.jpg",
                "thumbnailUrl":"https://res.cloudinary.com/test/image/upload/c_limit,h_96,w_96/image.jpg",
                "previewUrl":"https://res.cloudinary.com/test/image/upload/c_limit,h_480,w_480/image.jpg"}}
                """.formatted(media, media);
        assertThat(PublicMediaImage.fromVerifiedMetadata(media, json.readTree(platform))
                        .id())
                .isEqualTo(media);
        assertThatThrownBy(() -> PublicMediaImage.fromVerifiedShopMetadata(shop, media, json.readTree(platform)))
                .isInstanceOf(IllegalArgumentException.class);
        String scoped = platform.replace("PLATFORM", "SHOP").replace("\"shopId\":null", "\"shopId\":\"" + shop + "\"");
        assertThat(PublicMediaImage.fromVerifiedShopMetadata(shop, media, json.readTree(scoped))
                        .id())
                .isEqualTo(media);
        assertThatThrownBy(() -> PublicMediaImage.fromVerifiedMetadata(media, json.readTree(scoped)))
                .isInstanceOf(IllegalArgumentException.class);
        for (String invalid : new String[] {
            scoped.replace("https://", "http://"),
            scoped.replace("res.cloudinary.com/", "user:secret@res.cloudinary.com/"),
            scoped.replace("/image.jpg", "/../image.jpg"),
            scoped.replace("h_96,w_96", "h_480,w_480"),
            scoped.replace("image.jpg\"", "image.jpg#fragment\"")
        }) {
            assertThatThrownBy(() -> PublicMediaImage.fromVerifiedShopMetadata(shop, media, json.readTree(invalid)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
