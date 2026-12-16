package com.kova.shared.web;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * OpenAPI spec at {@code /v3/api-docs}, UI at {@code /swagger-ui.html} (API role only).
 * The spec is the contract the frontend generates its TypeScript types from (SYSTEM.md §18).
 */
@Configuration(proxyBeanMethods = false)
@Profile("api")
public class OpenApiConfig {

    @Bean
    OpenAPI kovaOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Kova API")
                .version("v1")
                .description("Marketplace with escrow. Errors use RFC 9457 Problem Details with `code` and `requestId`."));
    }
}
