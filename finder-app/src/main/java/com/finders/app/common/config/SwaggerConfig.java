package com.finders.app.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Springdoc OpenAPI 문서 메타데이터. 스캔·UI 경로는 {@code application.yaml}의 {@code springdoc.*} 참고. */
@Configuration
public class SwaggerConfig {

    private static final String API_TITLE = "404 Finders API 명세서";
    private static final String API_VERSION = "v1.0.0";

    @Bean
    public OpenAPI openAPI() {

        String jwtSchemeName = "jwtAuth";
        SecurityRequirement securityRequirement = new SecurityRequirement().addList(jwtSchemeName);
        Components components = new Components()
                .addSecuritySchemes(jwtSchemeName, new SecurityScheme()
                        .name(jwtSchemeName)
                        .type(SecurityScheme.Type.HTTP) // HTTP 헤더 인증 방식
                        .scheme("bearer")
                        .bearerFormat("JWT"));

        return new OpenAPI()
                .openapi("3.1.0")
                .addSecurityItem(securityRequirement)
                .components(components)
                .info(new Info()
                        .title(API_TITLE)
                        .version(API_VERSION)
                        .description("""
                                404 Finders 서비스 REST API 명세입니다. 로컬 개발 시 Swagger UI로 요청/응답 스키마를 확인할 수 있습니다.
                                성공·실패 본문은 공통 객체 ApiResponse(JSON)로 통일되어 있으며, HTTP 상태 코드와 함께 해석하세요."""));
    }
}
