package com.ecommerce.api.product.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ProductTimeConfiguration {
    @Bean
    Clock productClock() {
        return Clock.systemUTC();
    }
}
