package com.ecommerce.api.category.adapter.http;

import java.util.UUID;

import org.springframework.stereotype.Component;

import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.error.CommonError;
import com.ecommerce.api.shared.error.MediaDependencyException;
import com.ecommerce.api.shared.media.MediaMetadataTransport;
import com.ecommerce.api.shared.model.PublicMediaImage;

import tools.jackson.databind.json.JsonMapper;

@Component
public class CategoryMediaClient {
    private final MediaMetadataTransport transport;
    private final JsonMapper json;

    public CategoryMediaClient(MediaMetadataTransport transport, JsonMapper json) {
        this.transport = transport;
        this.json = json;
    }

    public PublicMediaImage requirePlatformReadyImage(UUID assetId, String token) {
        MediaMetadataTransport.Response response = transport.get(assetId, token);
        if (response.status() == 401 || response.status() == 403 || response.status() == 404) {
            throw new BusinessException(CommonError.BAD_REQUEST, "The selected image cannot be assigned.");
        }
        if (response.status() != 200) throw new MediaDependencyException();
        try {
            return PublicMediaImage.fromVerifiedMetadata(assetId, json.readTree(response.body()));
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(CommonError.BAD_REQUEST, "The selected image cannot be assigned.");
        } catch (Exception exception) {
            throw new MediaDependencyException();
        }
    }
}
