package com.finders.app.common.config;

import com.finders.app.common.doc.OpenApiConstants;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Springdoc OpenAPI 문서 메타데이터. 스캔·UI 경로는 {@code application.yaml}의 {@code springdoc.*} 참고. */
@Configuration
public class SwaggerConfig {

    private static final String API_TITLE = "404 Finders API 명세서";
    private static final String API_VERSION = "v1.0.0";

    /**
     * Swagger UI 태그(섹션) 표시 순서. {@code @Tag(name)} 값과 이름이 일치해야 한다.
     */
    private static final List<Tag> API_TAGS_IN_DISPLAY_ORDER = List.of(
            new Tag().name("Auth").description("로그인·토큰 재발급·로그아웃"),
            new Tag().name("EmailAuth").description("이메일 인증번호 발송"),
            new Tag().name("Auth-Join").description("회원가입·탈퇴"),
            new Tag().name("User").description("사용자 정보"),
            new Tag().name("LostItem").description("분실물"),
            new Tag().name("LostItemComment").description("분실물 댓글"),
            new Tag().name("FoundItem").description("습득물"),
            new Tag().name("FoundItemComment").description("습득물 댓글")
    );

    @Bean
    public OpenAPI openAPI() {

        String jwtSchemeName = OpenApiConstants.JWT_SCHEME;
        Components components = new Components()
                .addSecuritySchemes(jwtSchemeName, new SecurityScheme()
                        .name(jwtSchemeName)
                        .type(SecurityScheme.Type.HTTP) // HTTP 헤더 인증 방식
                        .scheme("bearer")
                        .bearerFormat("JWT"));

        return new OpenAPI()
                .openapi("3.1.0")
                .components(components)
                .info(new Info()
                        .title(API_TITLE)
                        .version(API_VERSION)
                        .description("""
                                404 Finders 서비스 REST API 명세입니다. 로컬 개발 시 Swagger UI로 요청/응답 스키마를 확인할 수 있습니다.
                                성공·실패 본문은 공통 객체 ApiResponse(JSON)로 통일되어 있으며, HTTP 상태 코드와 함께 해석하세요."""));
    }

    /**
     * Springdoc이 컨트롤러를 스캔한 뒤 tags 목록을 덮어쓰므로, 최종 OpenAPI에 표시 순서를 다시 적용한다.
     */
    @Bean
    public OpenApiCustomizer apiTagOrderCustomizer() {
        return openApi -> {
            Map<String, Tag> scannedByName = new LinkedHashMap<>();
            if (openApi.getTags() != null) {
                for (Tag tag : openApi.getTags()) {
                    scannedByName.putIfAbsent(tag.getName(), tag);
                }
            }

            List<Tag> ordered = new ArrayList<>();
            for (Tag preferred : API_TAGS_IN_DISPLAY_ORDER) {
                if (scannedByName.containsKey(preferred.getName())) {
                    ordered.add(new Tag()
                            .name(preferred.getName())
                            .description(preferred.getDescription()));
                    scannedByName.remove(preferred.getName());
                }
            }
            ordered.addAll(scannedByName.values());
            openApi.setTags(ordered);
        };
    }
}
