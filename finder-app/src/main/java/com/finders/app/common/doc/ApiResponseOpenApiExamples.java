package com.finders.app.common.doc;

/** Swagger {@code @ExampleObject}용 JSON 문자열. {@code value}는 컴파일 상수만 가능해 응답별로 분리. */
public final class ApiResponseOpenApiExamples {

    private ApiResponseOpenApiExamples() {
    }

    // --- Auth: login / reissue / logout ---

    public static final String LOGIN_200 =
            "{\"success\":true,\"message\":\"로그인 성공\",\"data\":{"
                    + "\"accessToken\":\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJleGFtcGxlIjoiYWNjZXNzIn0.example\","
                    + "\"refreshToken\":\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJleGFtcGxlIjoicmVmcmVzaCJ9.example\""
                    + "}}";

    public static final String REISSUE_200 =
            "{\"success\":true,\"message\":\"토큰 재발급 성공\",\"data\":{"
                    + "\"accessToken\":\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJleGFtcGxlIjoiYWNjZXNzIn0.new\","
                    + "\"refreshToken\":\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJleGFtcGxlIjoicmVmcmVzaCJ9.new\""
                    + "}}";

    public static final String LOGOUT_200 =
            "{\"success\":true,\"message\":\"로그아웃되었습니다.\",\"data\":null}";

    public static final String LOGIN_400 =
            "{\"success\":false,\"message\":\"비밀번호가 일치하지 않습니다.\",\"data\":null,\"errors\":null}";

    public static final String REISSUE_400 =
            "{\"success\":false,\"message\":\"리프레시 토큰이 만료되었거나 유효하지 않습니다.\",\"data\":null,\"errors\":null}";

    // --- Auth: join ---

    public static final String JOIN_200 =
            "{\"success\":true,\"message\":\"회원가입이 완료되었습니다.\",\"data\":null}";

    public static final String JOIN_400_VALIDATION =
            "{\"success\":false,\"message\":\"입력 값을 확인해 주세요.\",\"data\":null,\"errors\":{\"email\":\"건국대학교 이메일(@konkuk.ac.kr)만 사용 가능합니다.\"}}";

    public static final String JOIN_400_BUSINESS =
            "{\"success\":false,\"message\":\"이미 가입된 이메일입니다.\",\"data\":null,\"errors\":null}";

    // --- Auth: email ---

    public static final String EMAIL_SEND_200 =
            "{\"success\":true,\"message\":\"인증번호가 발송되었습니다.\",\"data\":null}";

    public static final String EMAIL_SEND_400 =
            "{\"success\":false,\"message\":\"요청을 처리할 수 없습니다.\",\"data\":null,\"errors\":null}";

    // --- Auth: withdraw ---

    public static final String WITHDRAW_200 =
            "{\"success\":true,\"message\":\"사용자 탈퇴 및 데이터 삭제가 완료되었습니다.\",\"data\":null}";

    public static final String WITHDRAW_400 =
            "{\"success\":false,\"message\":\"존재하지 않는 사용자입니다.\",\"data\":null,\"errors\":null}";

    // --- User ---

    public static final String USER_ME_200 =
            "{\"success\":true,\"message\":\"사용자 정보 조회 성공\",\"data\":{"
                    + "\"email\":\"student@konkuk.ac.kr\","
                    + "\"message\":\"환영합니다! JWT 인증 보안 검색대를 무사히 통과하셨습니다.\""
                    + "}}";

    // --- Found item ---

    public static final String FOUND_ITEM_LIST_200 =
            "{\"success\":true,\"message\":\"건물별 습득물 목록 조회 성공\",\"data\":["
                    + "{"
                    + "\"id\":1,"
                    + "\"title\":\"야외 습득 테스트\","
                    + "\"kind\":\"지갑\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"OUTDOOR\","
                    + "\"associatedBuildingNames\":[\"행정관\",\"언어교육원\"],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\""
                    + "}"
                    + "]}";

    public static final String FOUND_ITEM_LIST_200_EMPTY =
            "{\"success\":true,\"message\":\"건물별 습득물 목록 조회 성공\",\"data\":[]}";

    public static final String FOUND_ITEM_LIST_400 =
            "{\"success\":false,\"message\":\"등록되지 않은 건물명입니다: 없는건물\",\"data\":null,\"errors\":null}";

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

    /** POST /api/v1/found-items */
    public static final String FOUND_ITEM_CREATE_200 =
            "{\"success\":true,\"message\":\"습득물이 등록되었습니다.\",\"data\":{"
                    + "\"id\":2,"
                    + "\"userId\":1,"
                    + "\"title\":\"검은 지갑 습득\","
                    + "\"kind\":\"지갑\","
                    + "\"content\":\"행정관 1층 로비에서 검은색 지갑을 주웠습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/new.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"INDOOR\","
                    + "\"buildingName\":\"행정관\","
                    + "\"floor\":1,"
                    + "\"latitude\":null,"
                    + "\"longitude\":null,"
                    + "\"associatedBuildingNames\":[\"행정관\"],"
                    + "\"createdAt\":\"2026-05-16T23:00:00\","
                    + "\"updatedAt\":\"2026-05-16T23:00:00\""
                    + "}}";

    /** GET /api/v1/found-items/{id}/matches — 200 COMPLETED */
    public static final String FOUND_ITEM_MATCHES_200 =
            "{\"success\":true,\"message\":\"습득물 위치 매칭 후보 조회 성공\",\"data\":{"
                    + "\"status\":\"COMPLETED\","
                    + "\"matches\":["
                    + "{"
                    + "\"locationScore\":1.0,"
                    + "\"lostItem\":{"
                    + "\"id\":1,"
                    + "\"title\":\"검은 지갑 분실\","
                    + "\"kind\":\"지갑\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\""
                    + "}"
                    + "}"
                    + "]"
                    + "}}";

    public static final String FOUND_ITEM_MATCHES_200_EMPTY =
            "{\"success\":true,\"message\":\"습득물 위치 매칭 후보 조회 성공\",\"data\":{"
                    + "\"status\":\"COMPLETED\","
                    + "\"matches\":[]"
                    + "}}";

    /** GET /api/v1/found-items/{id}/matches — 202 CALCULATING */
    public static final String FOUND_ITEM_MATCHES_202 =
            "{\"success\":true,\"message\":\"매칭 결과를 계산 중입니다.\",\"data\":{"
                    + "\"status\":\"CALCULATING\","
                    + "\"matches\":[]"
                    + "}}";

    /** GET /api/v1/found-items/{id}/matches — 503 FAILED */
    public static final String FOUND_ITEM_MATCHES_503 =
            "{\"success\":true,\"message\":\"매칭 계산에 실패했습니다. 잠시 후 다시 시도해 주세요.\",\"data\":{"
                    + "\"status\":\"FAILED\","
                    + "\"matches\":[]"
                    + "}}";

    public static final String FOUND_ITEM_RETURN_200 =
            "{\"success\":true,\"message\":\"습득물이 반환 완료 처리되었습니다.\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":1,"
                    + "\"title\":\"야외 습득 테스트\","
                    + "\"kind\":\"지갑\","
                    + "\"content\":\"행정관 서쪽 야외에서 습득 테스트합니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/359adcee-bf82-4e1e-8c46-2a334d02d38b.png\","
                    + "\"itemStatus\":\"RETURNED\","
                    + "\"locationType\":\"OUTDOOR\","
                    + "\"buildingName\":null,"
                    + "\"floor\":null,"
                    + "\"latitude\":37.5429,"
                    + "\"longitude\":127.0751,"
                    + "\"associatedBuildingNames\":[\"행정관\",\"언어교육원\"],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\","
                    + "\"updatedAt\":\"2026-05-16T23:10:00\""
                    + "}}";

    public static final String FOUND_ITEM_NOT_FOUND_404 =
            "{\"success\":false,\"message\":\"존재하지 않는 습득물입니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_FORBIDDEN_403 =
            "{\"success\":false,\"message\":\"작성자만 상태를 변경할 수 있습니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_CONFLICT_409 =
            "{\"success\":false,\"message\":\"이미 반환 완료된 습득물입니다.\",\"data\":null,\"errors\":null}";

    // --- Lost item ---

    public static final String LOST_ITEM_LIST_200 =
            "{\"success\":true,\"message\":\"분실물 목록 조회 성공\",\"data\":["
                    + "{"
                    + "\"id\":1,"
                    + "\"title\":\"에어팟 분실했습니다..\","
                    + "\"kind\":\"이어폰\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\""
                    + "}"
                    + "]}";

    public static final String LOST_ITEM_LIST_200_EMPTY =
            "{\"success\":true,\"message\":\"분실물 목록 조회 성공\",\"data\":[]}";

    public static final String LOST_ITEM_GET_200 =
            "{\"success\":true,\"message\":\"분실물 상세 조회 성공\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":2,"
                    + "\"title\":\"에어팟 분실했습니다..\","
                    + "\"kind\":\"이어폰\","
                    + "\"content\":\"어제 오후 경영관에서 분실한 것 같습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"indoorSpots\":[{\"buildingName\":\"경영관\",\"floor\":3,\"sortOrder\":0}],"
                    + "\"outdoorPoints\":[{\"latitude\":37.5441,\"longitude\":127.0759,\"sortOrder\":0}],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\","
                    + "\"updatedAt\":\"2026-05-16T22:33:09.815988\""
                    + "}}";

    /** POST /api/v1/lost-items */
    public static final String LOST_ITEM_CREATE_200 =
            "{\"success\":true,\"message\":\"분실물이 등록되었습니다.\",\"data\":{"
                    + "\"id\":2,"
                    + "\"userId\":1,"
                    + "\"title\":\"검은 지갑 분실\","
                    + "\"kind\":\"지갑\","
                    + "\"content\":\"행정관 1층 근처에서 분실했습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/new.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"indoorSpots\":[{\"buildingName\":\"행정관\",\"floor\":1,\"sortOrder\":0}],"
                    + "\"outdoorPoints\":[],"
                    + "\"createdAt\":\"2026-05-16T23:00:00\","
                    + "\"updatedAt\":\"2026-05-16T23:00:00\""
                    + "}}";

    /** GET /api/v1/lost-items/{id}/matches — 200 COMPLETED */
    public static final String LOST_ITEM_MATCHES_200 =
            "{\"success\":true,\"message\":\"분실물 위치 매칭 후보 조회 성공\",\"data\":{"
                    + "\"status\":\"COMPLETED\","
                    + "\"matches\":["
                    + "{"
                    + "\"locationScore\":1.0,"
                    + "\"foundItem\":{"
                    + "\"id\":1,"
                    + "\"title\":\"검은 지갑 습득\","
                    + "\"kind\":\"지갑\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"INDOOR\","
                    + "\"associatedBuildingNames\":[\"행정관\"],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\""
                    + "}"
                    + "}"
                    + "]"
                    + "}}";

    public static final String LOST_ITEM_MATCHES_200_EMPTY =
            "{\"success\":true,\"message\":\"분실물 위치 매칭 후보 조회 성공\",\"data\":{"
                    + "\"status\":\"COMPLETED\","
                    + "\"matches\":[]"
                    + "}}";

    /** GET /api/v1/lost-items/{id}/matches — 202 CALCULATING */
    public static final String LOST_ITEM_MATCHES_202 =
            "{\"success\":true,\"message\":\"매칭 결과를 계산 중입니다.\",\"data\":{"
                    + "\"status\":\"CALCULATING\","
                    + "\"matches\":[]"
                    + "}}";

    /** GET /api/v1/lost-items/{id}/matches — 503 FAILED */
    public static final String LOST_ITEM_MATCHES_503 =
            "{\"success\":true,\"message\":\"매칭 계산에 실패했습니다. 잠시 후 다시 시도해 주세요.\",\"data\":{"
                    + "\"status\":\"FAILED\","
                    + "\"matches\":[]"
                    + "}}";

    public static final String LOST_ITEM_RETURN_200 =
            "{\"success\":true,\"message\":\"분실물이 해결 완료 처리되었습니다.\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":2,"
                    + "\"title\":\"에어팟 분실했습니다..\","
                    + "\"kind\":\"이어폰\","
                    + "\"content\":\"어제 오후 경영관에서 분실한 것 같습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/example.png\","
                    + "\"itemStatus\":\"RETURNED\","
                    + "\"indoorSpots\":[{\"buildingName\":\"경영관\",\"floor\":3,\"sortOrder\":0}],"
                    + "\"outdoorPoints\":[],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\","
                    + "\"updatedAt\":\"2026-05-16T23:10:00\""
                    + "}}";

    public static final String LOST_ITEM_NOT_FOUND_404 =
            "{\"success\":false,\"message\":\"존재하지 않는 분실물입니다.\",\"data\":null,\"errors\":null}";

    public static final String LOST_ITEM_FORBIDDEN_403 =
            "{\"success\":false,\"message\":\"작성자만 상태를 변경할 수 있습니다.\",\"data\":null,\"errors\":null}";

    public static final String LOST_ITEM_CONFLICT_409 =
            "{\"success\":false,\"message\":\"이미 해결 완료된 분실물입니다.\",\"data\":null,\"errors\":null}";
}
