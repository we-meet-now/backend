package com.wemeetnow.auth_service.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {
    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .components(new Components().addSecuritySchemes(
                        "middleCraftBearer",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("회원 access_token 또는 guest_token을 입력하세요.")
                ))
                .info(apiInfo());
    }
    private Info apiInfo() {
        return new Info()
                .title("WeMeetNow API(auth-service)")
                .description("WeMeetNow 프로젝트 Swagger UI 입니다.")
                .version("1.0.0");
    }
}
