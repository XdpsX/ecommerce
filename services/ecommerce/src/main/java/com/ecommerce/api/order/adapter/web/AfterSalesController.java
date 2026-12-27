package com.ecommerce.api.order.adapter.web;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.api.order.dto.AfterSalesInput;
import com.ecommerce.api.order.dto.AfterSalesListQuery;
import com.ecommerce.api.order.dto.AfterSalesView;
import com.ecommerce.api.order.dto.AfterSalesView.Receipt;
import com.ecommerce.api.order.service.AfterSalesService;
import com.ecommerce.api.shared.security.CurrentActor;
import com.ecommerce.api.shared.web.PageResponse;

import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/shops/{shopId}")
public class AfterSalesController {
    private final AfterSalesService service;

    @PostMapping("/after-sales")
    Receipt open(
            @PathVariable UUID shopId, @Valid @RequestBody AfterSalesInput.Open input, JwtAuthenticationToken auth) {
        return service.open(shopId, input, CurrentActor.id(auth));
    }

    @PostMapping("/after-sales/{caseId}/cancel")
    Receipt cancel(
            @PathVariable UUID shopId,
            @PathVariable UUID caseId,
            @Valid @RequestBody AfterSalesInput.Cancel input,
            JwtAuthenticationToken auth) {
        return service.cancel(shopId, caseId, input, CurrentActor.id(auth));
    }

    @PostMapping("/after-sales/{caseId}/receive")
    Receipt receive(
            @PathVariable UUID shopId,
            @PathVariable UUID caseId,
            @Valid @RequestBody AfterSalesInput.Receive input,
            JwtAuthenticationToken auth) {
        return service.receive(shopId, caseId, input, CurrentActor.id(auth));
    }

    @PostMapping("/after-sales/{caseId}/refund")
    Receipt recordRefund(
            @PathVariable UUID shopId,
            @PathVariable UUID caseId,
            @Valid @RequestBody AfterSalesInput.Refund input,
            JwtAuthenticationToken auth) {
        return service.recordRefund(shopId, caseId, input, CurrentActor.id(auth));
    }

    @GetMapping("/after-sales/{caseId}/commands/{commandId}")
    Receipt receipt(
            @PathVariable UUID shopId,
            @PathVariable UUID caseId,
            @PathVariable UUID commandId,
            JwtAuthenticationToken auth) {
        return service.receipt(shopId, caseId, commandId, CurrentActor.id(auth));
    }

    @GetMapping("/after-sales")
    PageResponse<AfterSalesView.Summary> list(
            @PathVariable UUID shopId, @Valid @ModelAttribute AfterSalesListQuery query, JwtAuthenticationToken auth) {
        return PageResponse.from(service.list(shopId, query, CurrentActor.id(auth)));
    }

    @GetMapping("/after-sales/{caseId}")
    AfterSalesView.Detail detail(@PathVariable UUID shopId, @PathVariable UUID caseId, JwtAuthenticationToken auth) {
        return service.detail(shopId, caseId, CurrentActor.id(auth));
    }

    @GetMapping("/orders/{orderId}/after-sales-context")
    AfterSalesView.Context context(@PathVariable UUID shopId, @PathVariable UUID orderId, JwtAuthenticationToken auth) {
        return service.context(shopId, orderId, CurrentActor.id(auth));
    }
}
