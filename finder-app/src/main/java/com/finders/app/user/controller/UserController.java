package com.finders.app.user.controller;

import com.finders.app.common.doc.ApiResponseOpenApiExamples;
import com.finders.app.common.doc.OpenApiConstants;
import com.finders.app.common.doc.schema.ApiResponseMyFoundItemsDoc;
import com.finders.app.common.doc.schema.ApiResponseMyLostItemsDoc;
import com.finders.app.common.doc.schema.ApiResponseUserMeDoc;
import com.finders.common.dto.ApiResponse;
import com.finders.common.dto.user.MyFoundItemsResponse;
import com.finders.common.dto.user.MyLostItemsResponse;
import com.finders.common.dto.user.UserMeResponse;
import com.finders.domain.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "User", description = "사용자 정보")
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(
            summary = "내 정보 조회",
            description = "JWT 인증된 사용자의 기본 정보를 조회합니다. "
                    + "JWT 필요. 미인증 시 Spring Security 기본 403 응답(ApiResponse 아님)."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseUserMeDoc.class),
                            examples = @ExampleObject(name = "성공", value = ApiResponseOpenApiExamples.USER_ME_200)
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미제공·유효하지 않음 (Spring Security 기본 JSON)",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(
                                    name = "미인증",
                                    value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                            )
                    )
            )
    })
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<UserMeResponse>> getMyInfo(Authentication authentication) {
        UserMeResponse response = userService.getMyInfo(authentication.getName());
        return ResponseEntity.ok(ApiResponse.success(response, "사용자 정보 조회 성공"));
    }

    @Operation(
            summary = "내 습득물 목록 조회",
            description = "JWT 인증된 사용자가 등록한 습득물 전체를 createdAt 내림차순으로 조회합니다. "
                    + "상태(SEARCHING/RETURNED)와 관계없이 모두 포함합니다."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseMyFoundItemsDoc.class),
                            examples = {
                                    @ExampleObject(name = "목록 있음", value = ApiResponseOpenApiExamples.USER_MY_FOUND_ITEMS_200),
                                    @ExampleObject(name = "목록 없음", value = ApiResponseOpenApiExamples.USER_MY_FOUND_ITEMS_200_EMPTY)
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미제공·유효하지 않음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(
                                    name = "미인증",
                                    value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                            )
                    )
            )
    })
    @GetMapping("/me/found-items")
    public ResponseEntity<ApiResponse<MyFoundItemsResponse>> listMyFoundItems(Authentication authentication) {
        MyFoundItemsResponse response = userService.listMyFoundItems(authentication.getName());
        return ResponseEntity.ok(ApiResponse.success(response, "내 습득물 목록 조회 성공"));
    }

    @Operation(
            summary = "내 분실물 목록 조회",
            description = "JWT 인증된 사용자가 등록한 분실물 전체를 createdAt 내림차순으로 조회합니다. "
                    + "상태(SEARCHING/RETURNED)와 관계없이 모두 포함합니다."
    )
    @SecurityRequirement(name = OpenApiConstants.JWT_SCHEME)
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "200",
                    description = "조회 성공",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = ApiResponseMyLostItemsDoc.class),
                            examples = {
                                    @ExampleObject(name = "목록 있음", value = ApiResponseOpenApiExamples.USER_MY_LOST_ITEMS_200),
                                    @ExampleObject(name = "목록 없음", value = ApiResponseOpenApiExamples.USER_MY_LOST_ITEMS_200_EMPTY)
                            }
                    )
            ),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(
                    responseCode = "403",
                    description = "JWT 미제공·유효하지 않음",
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            examples = @ExampleObject(
                                    name = "미인증",
                                    value = ApiResponseOpenApiExamples.AUTHENTICATION_REQUIRED_403
                            )
                    )
            )
    })
    @GetMapping("/me/lost-items")
    public ResponseEntity<ApiResponse<MyLostItemsResponse>> listMyLostItems(Authentication authentication) {
        MyLostItemsResponse response = userService.listMyLostItems(authentication.getName());
        return ResponseEntity.ok(ApiResponse.success(response, "내 분실물 목록 조회 성공"));
    }
}
