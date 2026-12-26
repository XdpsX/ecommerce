package com.ecommerce.api.product.adapter.http;

import java.time.Duration;
import java.util.UUID;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shared.error.MediaDependencyException;
import com.ecommerce.api.shared.media.MediaMetadataTransport;
import com.ecommerce.api.shared.model.PublicMediaImage;

import tools.jackson.databind.json.JsonMapper;

@Component
public class ProductMediaClient {
    private final MediaMetadataTransport transport;
    private final JsonMapper json;

    public ProductMediaClient(MediaMetadataTransport transport, JsonMapper json) {
        this.transport = transport;
        this.json = json;
    }

    public PublicMediaImage requireShopReadyImage(UUID shopId, UUID mediaId, String token, Duration remainingDeadline) {
        MediaMetadataTransport.Response response = transport.getShop(shopId, mediaId, token, remainingDeadline);
        if (response.status() == 401) throw new BadCredentialsException("Media authentication rejected");
        if (response.status() == 403) throw new AccessDeniedException("Media permission denied");
        if (response.status() == 404) throw unassignable();
        if (response.status() != 200) throw new MediaDependencyException();
        try {
            return PublicMediaImage.fromVerifiedShopMetadata(shopId, mediaId, json.readTree(response.body()));
        } catch (IllegalArgumentException exception) {
            throw unassignable();
        } catch (Exception exception) {
            throw new MediaDependencyException();
        }
    }

    private static BusinessException unassignable() {
        return new BusinessException(CommonError.BAD_REQUEST, "The selected image cannot be assigned.");
    }
}
