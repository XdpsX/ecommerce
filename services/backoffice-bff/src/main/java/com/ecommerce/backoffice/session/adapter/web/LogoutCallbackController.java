package com.ecommerce.backoffice.session.adapter.web;

import java.net.URI;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ecommerce.backoffice.shared.security.LogoutCorrelationStore;

import reactor.core.publisher.Mono;

@RestController
public class LogoutCallbackController {
    private final LogoutCorrelationStore correlation;
    private final String origin;

    public LogoutCallbackController(LogoutCorrelationStore correlation, @Value("${bff.public-origin}") String origin) {
        this.correlation = correlation;
        this.origin = origin;
    }

    @GetMapping("/bff/logout/callback")
    public Mono<ResponseEntity<Void>> callback(@RequestParam(required = false) String state) {
        return correlation.consume(state).map(valid -> {
            HttpHeaders headers = new HttpHeaders();
            headers.setLocation(URI.create(origin + (valid ? "/login?logout=complete" : "/login?logout=unconfirmed")));
            headers.setCacheControl("no-store");
            return new ResponseEntity<Void>(headers, HttpStatus.SEE_OTHER);
        });
    }
}
