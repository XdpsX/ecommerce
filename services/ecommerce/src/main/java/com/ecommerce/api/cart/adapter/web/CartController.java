package com.ecommerce.api.cart.adapter.web;

import java.util.UUID;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.cart.CartError;
import com.ecommerce.api.cart.CartInput;
import com.ecommerce.api.cart.CartService;
import com.ecommerce.api.cart.CartView;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.JsonNode;

@RestController
@RequiredArgsConstructor
class CartController {
    private static final String CART = "/api/customer/shops/{shopId}/cart";
    private final CartService carts;

    @PostMapping("/api/public/shops/{shopId}/cart/quote")
    CartView quote(@PathVariable UUID shopId, @RequestBody JsonNode body) {
        return carts.quote(shopId, CartInput.quote(body));
    }

    @GetMapping("/api/customer/carts")
    CartView.Index index(JwtAuthenticationToken token, @RequestParam(defaultValue = "0") int page) {
        return carts.index(CurrentActor.id(token), page);
    }

    @GetMapping(CART)
    CartView get(JwtAuthenticationToken token, @PathVariable UUID shopId) {
        return carts.get(CurrentActor.id(token), shopId);
    }

    @PutMapping(CART)
    CartView replace(
            JwtAuthenticationToken token,
            @PathVariable UUID shopId,
            @RequestHeader("X-Storefront-Subject") String expected,
            @RequestBody JsonNode body) {
        return carts.replace(subject(token, expected), shopId, CartInput.update(body));
    }

    @PostMapping(CART + "/imports")
    CartView.ImportReceipt importGuest(
            JwtAuthenticationToken token,
            @PathVariable UUID shopId,
            @RequestHeader("X-Storefront-Subject") String expected,
            @RequestBody JsonNode body) {
        return carts.importGuest(subject(token, expected), shopId, CartInput.guest(body));
    }

    @GetMapping(CART + "/imports/{importId}")
    CartView.ImportReceipt findImport(
            JwtAuthenticationToken token, @PathVariable UUID shopId, @PathVariable UUID importId) {
        return carts.findImport(CurrentActor.id(token), shopId, importId);
    }

    private static UUID subject(JwtAuthenticationToken token, String expected) {
        UUID subject = CurrentActor.id(token);
        if (!subject.toString().equals(expected)) throw new BusinessException(CartError.CART_SESSION_CHANGED);
        return subject;
    }
}
