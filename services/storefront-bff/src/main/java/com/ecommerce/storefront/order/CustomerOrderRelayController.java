package com.ecommerce.storefront.order;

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
@RequestMapping("/api/storefront/customer")
class CustomerOrderRelayController {
    private static final String ORDERS = "/shops/{shopId}/orders";
    private final CustomerRelay relay;

    CustomerOrderRelayController(CustomerRelay relay) {
        this.relay = relay;
    }

    @PostMapping(value = ORDERS, consumes = MediaType.APPLICATION_JSON_VALUE)
    Mono<ResponseEntity<byte[]>> place(
            @PathVariable UUID shopId,
            @RequestHeader(SUBJECT) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session,
            @RequestBody byte[] body) {
        return relay.account(user, session, expected, HttpMethod.POST, path(shopId), body);
    }

    @GetMapping("/orders")
    Mono<ResponseEntity<byte[]>> index(
            @RequestParam(defaultValue = "0") int page,
            @RequestHeader(SUBJECT) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session) {
        return relay.account(user, session, expected, HttpMethod.GET, "/api/customer/orders?page=" + page, null);
    }

    @GetMapping(ORDERS + "/{orderId}")
    Mono<ResponseEntity<byte[]>> detail(
            @PathVariable UUID shopId,
            @PathVariable UUID orderId,
            @RequestHeader(SUBJECT) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session) {
        return relay.account(user, session, expected, HttpMethod.GET, path(shopId) + "/" + orderId, null);
    }

    @GetMapping(ORDERS + "/{orderId}/placement")
    Mono<ResponseEntity<byte[]>> receipt(
            @PathVariable UUID shopId,
            @PathVariable UUID orderId,
            @RequestHeader(SUBJECT) String expected,
            @AuthenticationPrincipal OidcUser user,
            WebSession session) {
        return relay.account(
                user, session, expected, HttpMethod.GET, path(shopId) + "/" + orderId + "/placement", null);
    }

    private static String path(UUID shop) {
        return "/api/customer/shops/" + shop + "/orders";
    }
}
