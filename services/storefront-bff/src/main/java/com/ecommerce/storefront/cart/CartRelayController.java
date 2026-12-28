package com.ecommerce.storefront.cart;

import static com.ecommerce.storefront.session.CustomerRelay.SUBJECT;

import java.util.UUID;

import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.WebSession;

import com.ecommerce.storefront.session.CustomerRelay;

import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/storefront")
class CartRelayController {
    private static final String CART = "/customer/shops/{shopId}/cart";
    private final CustomerRelay relay;

    CartRelayController(CustomerRelay relay) {
        this.relay = relay;
    }

    @PostMapping(value = "/shops/{shopId}/cart/quote", consumes = MediaType.APPLICATION_JSON_VALUE)
    Mono<ResponseEntity<byte[]>> quote(@PathVariable UUID shopId, @RequestBody byte[] body) {
        return relay.quote(shopId, body);
    }

    @GetMapping("/customer/carts")
    Mono<ResponseEntity<byte[]>> carts(
            @RequestParam(defaultValue = "0") int page,
            @RequestHeader(value = SUBJECT, required = false) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session) {
        return relay.account(user, session, expected, HttpMethod.GET, "/api/customer/carts?page=" + page, null);
    }

    @GetMapping({CART, CART + "/imports/{importId}"})
    Mono<ResponseEntity<byte[]>> read(
            @PathVariable UUID shopId,
            @PathVariable(required = false) UUID importId,
            @RequestHeader(value = SUBJECT, required = false) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session) {
        return relay.account(
                user,
                session,
                expected,
                HttpMethod.GET,
                path(shopId) + (importId == null ? "" : "/imports/" + importId),
                null);
    }

    @PutMapping(value = CART, consumes = MediaType.APPLICATION_JSON_VALUE)
    Mono<ResponseEntity<byte[]>> update(
            @PathVariable UUID shopId,
            @RequestHeader(value = SUBJECT, required = false) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session,
            @RequestBody byte[] body) {
        return relay.account(user, session, expected, HttpMethod.PUT, path(shopId), body);
    }

    @PostMapping(value = CART + "/imports", consumes = MediaType.APPLICATION_JSON_VALUE)
    Mono<ResponseEntity<byte[]>> merge(
            @PathVariable UUID shopId,
            @RequestHeader(value = SUBJECT, required = false) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session,
            @RequestBody byte[] body) {
        return relay.account(user, session, expected, HttpMethod.POST, path(shopId) + "/imports", body);
    }

    private static String path(UUID shopId) {
        return "/api/customer/shops/" + shopId + "/cart";
    }
}
