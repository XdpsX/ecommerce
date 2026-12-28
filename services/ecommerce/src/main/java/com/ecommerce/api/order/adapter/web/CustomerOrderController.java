package com.ecommerce.api.order.adapter.web;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.cart.CartError;
import com.ecommerce.api.order.dto.CustomerOrderView;
import com.ecommerce.api.order.dto.CustomerPlacement;
import com.ecommerce.api.order.dto.CustomerPlacementReceipt;
import com.ecommerce.api.order.exception.CheckoutAlreadyPlaced;
import com.ecommerce.api.order.exception.OrderError;
import com.ecommerce.api.order.service.OrderService;
import com.ecommerce.api.shared.error.ApiProblems;
import com.ecommerce.api.shared.error.BusinessException;
import com.ecommerce.api.shared.security.CurrentActor;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
class CustomerOrderController {
    private static final String ORDERS = "/api/customer/shops/{shopId}/orders";
    private static final String SUBJECT = "X-Storefront-Subject";
    private final OrderService orders;

    @PostMapping(ORDERS)
    ResponseEntity<CustomerPlacementReceipt> place(
            JwtAuthenticationToken token,
            @RequestHeader(SUBJECT) String expected,
            @PathVariable UUID shopId,
            @Valid @RequestBody CustomerPlacement input) {
        var result = orders.placeCustomer(shopId, input, subject(token, expected));
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(result.receipt());
    }

    @ExceptionHandler(CheckoutAlreadyPlaced.class)
    ProblemDetail alreadyPlaced(CheckoutAlreadyPlaced conflict, HttpServletRequest request) {
        var error = OrderError.CHECKOUT_ALREADY_PLACED;
        var problem =
                ApiProblems.create(HttpStatus.CONFLICT, error.code(), error.defaultMessage(), request.getRequestURI());
        problem.setProperty("orderId", conflict.orderId());
        return problem;
    }

    @GetMapping(ORDERS + "/{orderId}/placement")
    CustomerPlacementReceipt placement(
            JwtAuthenticationToken token,
            @RequestHeader(SUBJECT) String expected,
            @PathVariable UUID shopId,
            @PathVariable UUID orderId) {
        return orders.placement(subject(token, expected), shopId, orderId);
    }

    @GetMapping(ORDERS + "/{orderId}")
    CustomerOrderView.Detail detail(
            JwtAuthenticationToken token,
            @RequestHeader(SUBJECT) String expected,
            @PathVariable UUID shopId,
            @PathVariable UUID orderId) {
        return orders.customerDetail(subject(token, expected), shopId, orderId);
    }

    @GetMapping("/api/customer/orders")
    CustomerOrderView.Index index(
            JwtAuthenticationToken token,
            @RequestHeader(SUBJECT) String expected,
            @RequestParam(defaultValue = "0") int page) {
        return orders.customerIndex(subject(token, expected), page);
    }

    private static UUID subject(JwtAuthenticationToken token, String expected) {
        UUID subject = CurrentActor.id(token);
        if (!subject.toString().equals(expected)) throw new BusinessException(CartError.CART_SESSION_CHANGED);
        return subject;
    }
}
