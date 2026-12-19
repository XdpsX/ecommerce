package com.ecommerce.media.asset.adapter.web;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.media.asset.adapter.http.EcommerceShopAccessVerifier;
import com.ecommerce.media.asset.application.model.DirectUploadBatch;
import com.ecommerce.media.asset.application.model.MediaAssetView;
import com.ecommerce.media.asset.application.model.UploadIntentBatchResult;
import com.ecommerce.media.asset.application.model.UploadIntentDeclaration;
import com.ecommerce.media.asset.application.service.MediaAssetService;
import com.ecommerce.media.asset.application.service.MediaUploadIntentService;
import com.ecommerce.media.asset.domain.MediaScope;

@RestController
@RequestMapping("/api/shops/{shopId}/media")
public class ShopMediaController {
    private final MediaAssetService assets;
    private final MediaUploadIntentService intents;
    private final EcommerceShopAccessVerifier shopAccess;

    public ShopMediaController(
            MediaAssetService assets, MediaUploadIntentService intents, EcommerceShopAccessVerifier shopAccess) {
        this.assets = assets;
        this.intents = intents;
        this.shopAccess = shopAccess;
    }

    @PostMapping("/upload-intents")
    public ResponseEntity<DirectUploadBatch> create(
            @PathVariable UUID shopId,
            @Valid @RequestBody DirectUploadRequests.CreateBatch request,
            @AuthenticationPrincipal Jwt jwt) {
        verify(shopId, jwt);
        var files = request.files().stream()
                .map(file -> new UploadIntentDeclaration(
                        file.clientFileId(), file.filename(), file.contentType(), file.sizeBytes()))
                .toList();
        DirectUploadBatch result =
                intents.createBatch(UUID.fromString(jwt.getSubject()), MediaScope.shop(shopId), files);
        return ResponseEntity.created(URI.create("/api/shops/" + shopId + "/media/upload-intents"))
                .cacheControl(CacheControl.noStore())
                .body(result);
    }

    @PostMapping("/upload-intents/complete")
    public ResponseEntity<UploadIntentBatchResult> complete(
            @PathVariable UUID shopId,
            @Valid @RequestBody DirectUploadRequests.IntentIds request,
            @AuthenticationPrincipal Jwt jwt) {
        verify(shopId, jwt);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(intents.completeBatch(
                        UUID.fromString(jwt.getSubject()), MediaScope.shop(shopId), request.intentIds()));
    }

    @PostMapping("/upload-intents/status")
    public ResponseEntity<UploadIntentBatchResult> status(
            @PathVariable UUID shopId,
            @Valid @RequestBody DirectUploadRequests.IntentIds request,
            @AuthenticationPrincipal Jwt jwt) {
        verify(shopId, jwt);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(intents.getStatuses(
                        UUID.fromString(jwt.getSubject()), MediaScope.shop(shopId), request.intentIds()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<MediaAssetView> get(
            @PathVariable UUID shopId, @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        verify(shopId, jwt);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(assets.get(id, MediaScope.shop(shopId)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable UUID shopId, @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        verify(shopId, jwt);
        assets.requestDelete(id, MediaScope.shop(shopId));
        return ResponseEntity.accepted()
                .location(URI.create("/api/shops/" + shopId + "/media/" + id))
                .cacheControl(CacheControl.noStore())
                .build();
    }

    private void verify(UUID shopId, Jwt jwt) {
        shopAccess.verify(shopId, jwt.getTokenValue());
    }
}
