package com.finders.app.common.doc;

/** Swagger {@code @ExampleObject}용 JSON 문자열. {@code value}는 컴파일 상수만 가능해 응답별로 분리. */
public final class ApiResponseOpenApiExamples {

    private ApiResponseOpenApiExamples() {
    }

    public static final String JOIN_200 =
            "{\"success\":true,\"message\":\"회원가입이 완료되었습니다.\"}";
    public static final String JOIN_400_VALIDATION =
            "{\"success\":false,\"message\":\"입력 값을 확인해 주세요.\",\"errors\":{\"email\":\"건국대학교 이메일(@konkuk.ac.kr)만 사용 가능합니다.\"}}";
    public static final String JOIN_400_BUSINESS =
            "{\"success\":false,\"message\":\"이미 가입된 이메일입니다.\"}";

    public static final String EMAIL_SEND_200 =
            "{\"success\":true,\"message\":\"인증번호가 발송되었습니다.\"}";
    public static final String EMAIL_SEND_400 =
            "{\"success\":false,\"message\":\"요청을 처리할 수 없습니다.\"}";

    public static final String EMAIL_VERIFY_200 =
            "{\"success\":true,\"message\":\"인증에 성공하였습니다.\"}";
    public static final String EMAIL_VERIFY_400 =
            "{\"success\":false,\"message\":\"인증번호가 일치하지 않거나 만료되었습니다.\"}";

    public static final String WITHDRAW_200 =
            "{\"success\":true,\"message\":\"사용자 탈퇴 및 데이터 삭제가 완료되었습니다.\"}";
    public static final String WITHDRAW_400 =
            "{\"success\":false,\"message\":\"존재하지 않는 사용자입니다.\"}";
}
