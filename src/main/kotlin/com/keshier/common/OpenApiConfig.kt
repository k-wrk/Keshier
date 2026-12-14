package com.keshier.common

import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.info.License
import io.swagger.v3.oas.models.security.SecurityRequirement
import io.swagger.v3.oas.models.security.SecurityScheme
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenApiConfig {

    @Bean
    fun keshierOpenApi(): OpenAPI =
        OpenAPI()
            .info(
                Info()
                    .title("Keshier Billing API")
                    .version("v1")
                    .description(
                        "Multi-product, multi-provider billing and subscription service. " +
                            "Use a product Bearer API key for /v1/** endpoints or KESHIER_ADMIN_API_KEY for /v1/admin/**."
                    )
                    .license(
                        License()
                            .name("Apache 2.0")
                            .url("https://www.apache.org/licenses/LICENSE-2.0")
                    )
            )
            .addSecurityItem(SecurityRequirement().addList("bearerAuth"))
            .components(
                Components().addSecuritySchemes(
                    "bearerAuth",
                    SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("API Key")
                        .description("Product API Key (ksh_...) or Admin API Key (KESHIER_ADMIN_API_KEY)"),
                )
            )
}
