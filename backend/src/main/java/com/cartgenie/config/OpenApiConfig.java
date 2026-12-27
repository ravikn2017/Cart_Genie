package com.cartgenie.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI cartGenieOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("CartGenie API")
                        .version("v1")
                        .description("Log in from this page and the access token is filled into the bearer field for later calls. "
                                + "You can also paste an access token yourself. "
                                + "Register, login, refresh, the catalog, and the public inventory and review reads do not need a token."))
                .components(new Components().addSecuritySchemes(
                        BEARER_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Access token from POST /api/v1/auth/login or /register.")))
                .security(List.of(new SecurityRequirement().addList(BEARER_SCHEME)));
    }
}
