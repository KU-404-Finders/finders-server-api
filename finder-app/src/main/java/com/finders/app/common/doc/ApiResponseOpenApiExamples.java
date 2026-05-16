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

    public static final String WITHDRAW_200 =
            "{\"success\":true,\"message\":\"사용자 탈퇴 및 데이터 삭제가 완료되었습니다.\"}";
    public static final String WITHDRAW_400 =
            "{\"success\":false,\"message\":\"존재하지 않는 사용자입니다.\"}";

    /** GET /api/v1/found-items/{id} — INDOOR */
    public static final String FOUND_ITEM_GET_200_INDOOR =
            "{\"success\":true,\"message\":\"습득물 상세 조회 성공\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":4,"
                    + "\"title\":\"검은 지갑 습득\","
                    + "\"kind\":\"지갑\","
                    + "\"content\":\"행정관 1층 로비에서 검은색 지갑을 주웠습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"INDOOR\","
                    + "\"buildingName\":\"행정관\","
                    + "\"floor\":1,"
                    + "\"latitude\":null,"
                    + "\"longitude\":null,"
                    + "\"associatedBuildingNames\":[\"행정관\"],"
                    + "\"createdAt\":\"2026-05-14T23:27:58.229208\","
                    + "\"updatedAt\":\"2026-05-14T23:27:58.229208\""
                    + "}}";

    /** GET /api/v1/found-items/{id} — OUTDOOR */
    public static final String FOUND_ITEM_GET_200_OUTDOOR =
            "{\"success\":true,\"message\":\"습득물 상세 조회 성공\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":1,"
                    + "\"title\":\"야외 습득 테스트\","
                    + "\"kind\":\"지갑\","
                    + "\"content\":\"행정관 서쪽 야외에서 습득 테스트합니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/359adcee-bf82-4e1e-8c46-2a334d02d38b.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"OUTDOOR\","
                    + "\"buildingName\":null,"
                    + "\"floor\":null,"
                    + "\"latitude\":37.5429,"
                    + "\"longitude\":127.0751,"
                    + "\"associatedBuildingNames\":[\"행정관\",\"언어교육원\"],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\","
                    + "\"updatedAt\":\"2026-05-16T22:33:09.815988\""
                    + "}}";
}
