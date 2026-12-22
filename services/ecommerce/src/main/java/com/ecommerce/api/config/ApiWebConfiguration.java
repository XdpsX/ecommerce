package com.ecommerce.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.WebContentInterceptor;

@Configuration
public class ApiWebConfiguration implements WebMvcConfigurer {
    @Bean
    public WebContentInterceptor apiCacheControl() {
        var interceptor = new WebContentInterceptor();
        interceptor.setCacheControl(CacheControl.noStore());
        return interceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiCacheControl()).addPathPatterns("/api/**");
    }
}
