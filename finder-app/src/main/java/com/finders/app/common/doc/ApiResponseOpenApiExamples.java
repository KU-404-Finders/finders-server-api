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

    public static final String LOGIN_400_PASSWORD =
            "{\"success\":false,\"message\":\"비밀번호가 일치하지 않습니다.\",\"data\":null,\"errors\":null}";

    public static final String LOGIN_400_EMAIL_NOT_REGISTERED =
            "{\"success\":false,\"message\":\"가입되지 않은 이메일입니다.\",\"data\":null,\"errors\":null}";

    public static final String REISSUE_400_EXPIRED =
            "{\"success\":false,\"message\":\"리프레시 토큰이 만료되었거나 유효하지 않습니다.\",\"data\":null,\"errors\":null}";

    public static final String REISSUE_400_INVALID =
            "{\"success\":false,\"message\":\"유효하지 않은 리프레시 토큰입니다.\",\"data\":null,\"errors\":null}";

    public static final String REISSUE_400_NOT_REFRESH_TOKEN =
            "{\"success\":false,\"message\":\"리프레시 토큰만 재발급에 사용할 수 있습니다.\",\"data\":null,\"errors\":null}";

    /** JWT 미제공·만료 등 — Spring Security 기본 403 (ApiResponse 아님) */
    public static final String AUTHENTICATION_REQUIRED_403 =
            "{\"timestamp\":\"2026-05-22T10:00:00.000+00:00\",\"status\":403,\"error\":\"Forbidden\",\"path\":\"/api/v1/users/me\"}";

    /** {@link com.finders.app.common.exception.GlobalExceptionHandler} 검증 실패 공통 */
    public static final String VALIDATION_400 =
            "{\"success\":false,\"message\":\"입력 값을 확인해 주세요.\",\"data\":null,\"errors\":{\"title\":\"제목은 2자 이상 100자 이하여야 합니다.\"}}";

    // --- Auth: join ---

    public static final String JOIN_200 =
            "{\"success\":true,\"message\":\"회원가입이 완료되었습니다.\",\"data\":null}";

    public static final String JOIN_400_VALIDATION =
            "{\"success\":false,\"message\":\"입력 값을 확인해 주세요.\",\"data\":null,\"errors\":{\"email\":\"건국대학교 이메일(@konkuk.ac.kr)만 사용 가능합니다.\"}}";

    public static final String JOIN_400_BUSINESS =
            "{\"success\":false,\"message\":\"이미 가입된 이메일입니다.\",\"data\":null,\"errors\":null}";

    public static final String JOIN_400_AUTH_CODE =
            "{\"success\":false,\"message\":\"인증번호가 일치하지 않거나 만료되었습니다.\",\"data\":null,\"errors\":null}";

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
                    + "\"name\":\"홍길동\","
                    + "\"foundItemCount\":2,"
                    + "\"lostItemCount\":1"
                    + "}}";

    public static final String USER_MY_FOUND_ITEMS_200 =
            "{\"success\":true,\"message\":\"내 습득물 목록 조회 성공\",\"data\":{"
                    + "\"count\":1,"
                    + "\"items\":[{"
                    + "\"id\":1,"
                    + "\"title\":\"야외 습득 테스트\","
                    + "\"kind\":\"지갑\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"OUTDOOR\","
                    + "\"associatedBuildingNames\":[\"행정관\"],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\""
                    + "}]}}";

    public static final String USER_MY_FOUND_ITEMS_200_EMPTY =
            "{\"success\":true,\"message\":\"내 습득물 목록 조회 성공\",\"data\":{\"count\":0,\"items\":[]}}";

    public static final String USER_MY_LOST_ITEMS_200 =
            "{\"success\":true,\"message\":\"내 분실물 목록 조회 성공\",\"data\":{"
                    + "\"count\":1,"
                    + "\"items\":[{"
                    + "\"id\":1,"
                    + "\"title\":\"에어팟 분실했습니다..\","
                    + "\"kind\":\"이어폰\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/example.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\""
                    + "}]}}";

    public static final String USER_MY_LOST_ITEMS_200_EMPTY =
            "{\"success\":true,\"message\":\"내 분실물 목록 조회 성공\",\"data\":{\"count\":0,\"items\":[]}}";

    // --- Found item ---

    /** GET /api/v1/found-items — 전체 목록 */
    public static final String FOUND_ITEM_LIST_ALL_200 =
            "{\"success\":true,\"message\":\"습득물 목록 조회 성공\",\"data\":["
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

    public static final String FOUND_ITEM_LIST_ALL_200_EMPTY =
            "{\"success\":true,\"message\":\"습득물 목록 조회 성공\",\"data\":[]}";

    /** GET /api/v1/found-items?buildingName= — 건물별 목록 */
    public static final String FOUND_ITEM_LIST_BY_BUILDING_200 =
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

    public static final String FOUND_ITEM_LIST_BY_BUILDING_200_EMPTY =
            "{\"success\":true,\"message\":\"건물별 습득물 목록 조회 성공\",\"data\":[]}";

    public static final String FOUND_ITEM_LIST_400 =
            "{\"success\":false,\"message\":\"등록되지 않은 건물명입니다: 없는건물\",\"data\":null,\"errors\":null}";

    /** GET /api/v1/found-items/{id} — INDOOR */
    public static final String FOUND_ITEM_GET_200_INDOOR =
            "{\"success\":true,\"message\":\"습득물 상세 조회 성공\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":4,"
                    + "\"userName\":\"채민지\","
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
                    + "\"userName\":\"홍길동\","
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

    /** POST /api/v1/found-items — INDOOR */
    public static final String FOUND_ITEM_CREATE_200_INDOOR =
            "{\"success\":true,\"message\":\"습득물이 등록되었습니다.\",\"data\":{"
                    + "\"id\":2,"
                    + "\"userId\":1,"
                    + "\"userName\":\"홍길동\","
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

    /** POST /api/v1/found-items — OUTDOOR */
    public static final String FOUND_ITEM_CREATE_200_OUTDOOR =
            "{\"success\":true,\"message\":\"습득물이 등록되었습니다.\",\"data\":{"
                    + "\"id\":3,"
                    + "\"userId\":1,"
                    + "\"userName\":\"홍길동\","
                    + "\"title\":\"야외 습득 등록\","
                    + "\"kind\":\"지갑\","
                    + "\"content\":\"행정관 서쪽 야외에서 습득했습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/outdoor.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"OUTDOOR\","
                    + "\"buildingName\":null,"
                    + "\"floor\":null,"
                    + "\"latitude\":37.5429,"
                    + "\"longitude\":127.0751,"
                    + "\"associatedBuildingNames\":[\"행정관\",\"언어교육원\"],"
                    + "\"createdAt\":\"2026-05-16T23:05:00\","
                    + "\"updatedAt\":\"2026-05-16T23:05:00\""
                    + "}}";

    public static final String FOUND_ITEM_CREATE_400_IMAGE_REQUIRED =
            "{\"success\":false,\"message\":\"습득물 사진은 필수입니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_CREATE_400_IMAGE_SIZE =
            "{\"success\":false,\"message\":\"이미지 크기는 10MB 이하여야 합니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_CREATE_400_IMAGE_TYPE =
            "{\"success\":false,\"message\":\"이미지는 JPEG, PNG, WEBP 형식만 업로드할 수 있습니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_CREATE_400_VALIDATION =
            "{\"success\":false,\"message\":\"입력 값을 확인해 주세요.\",\"data\":null,\"errors\":{\"title\":\"제목은 2자 이상 100자 이하여야 합니다.\"}}";

    public static final String FOUND_ITEM_CREATE_400_LOCATION_CAMPUS =
            "{\"success\":false,\"message\":\"위치는 건국대학교 서울캠퍼스 경계 안에 있어야 합니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_CREATE_400_LOCATION_BUILDING =
            "{\"success\":false,\"message\":\"등록되지 않은 건물명입니다: 없는건물\",\"data\":null,\"errors\":null}";

    /** PATCH /api/v1/found-items/{id} */
    public static final String FOUND_ITEM_UPDATE_200 =
            "{\"success\":true,\"message\":\"습득물이 수정되었습니다.\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":4,"
                    + "\"userName\":\"채민지\","
                    + "\"title\":\"검은 지갑 습득 (수정)\","
                    + "\"kind\":\"지갑\","
                    + "\"content\":\"행정관 2층에서 검은색 지갑을 주웠습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/found-items/updated.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"locationType\":\"INDOOR\","
                    + "\"buildingName\":\"행정관\","
                    + "\"floor\":2,"
                    + "\"latitude\":null,"
                    + "\"longitude\":null,"
                    + "\"associatedBuildingNames\":[\"행정관\"],"
                    + "\"createdAt\":\"2026-05-14T23:27:58.229208\","
                    + "\"updatedAt\":\"2026-05-17T10:00:00\""
                    + "}}";

    public static final String FOUND_ITEM_MODIFY_FORBIDDEN_403 =
            "{\"success\":false,\"message\":\"작성자만 습득물을 수정하거나 삭제할 수 있습니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_MODIFY_CONFLICT_409 =
            "{\"success\":false,\"message\":\"이미 반환 완료된 습득물은 수정·삭제할 수 없습니다.\",\"data\":null,\"errors\":null}";

    public static final String FOUND_ITEM_DELETE_200 =
            "{\"success\":true,\"message\":\"습득물이 삭제되었습니다.\",\"data\":null}";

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
                    + "\"userName\":\"홍길동\","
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
                    + "\"userName\":\"김철수\","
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

    /** POST /api/v1/lost-items — 실내 위치만 */
    public static final String LOST_ITEM_CREATE_200_INDOOR =
            "{\"success\":true,\"message\":\"분실물이 등록되었습니다.\",\"data\":{"
                    + "\"id\":2,"
                    + "\"userId\":1,"
                    + "\"userName\":\"홍길동\","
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

    /** POST /api/v1/lost-items — 실외 경로만 */
    public static final String LOST_ITEM_CREATE_200_OUTDOOR =
            "{\"success\":true,\"message\":\"분실물이 등록되었습니다.\",\"data\":{"
                    + "\"id\":3,"
                    + "\"userId\":1,"
                    + "\"userName\":\"홍길동\","
                    + "\"title\":\"캠퍼스 길 분실\","
                    + "\"kind\":\"가방\","
                    + "\"content\":\"행정관·언어교육원 사이 길에서 분실한 것 같습니다.\","
                    + "\"imageUrl\":null,"
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"indoorSpots\":[],"
                    + "\"outdoorPoints\":[{\"latitude\":37.5429,\"longitude\":127.0751,\"sortOrder\":0}],"
                    + "\"createdAt\":\"2026-05-16T23:05:00\","
                    + "\"updatedAt\":\"2026-05-16T23:05:00\""
                    + "}}";

    /** POST /api/v1/lost-items — 실내+실외 혼합 */
    public static final String LOST_ITEM_CREATE_200_MIXED =
            "{\"success\":true,\"message\":\"분실물이 등록되었습니다.\",\"data\":{"
                    + "\"id\":4,"
                    + "\"userId\":1,"
                    + "\"userName\":\"홍길동\","
                    + "\"title\":\"에어팟 분실\","
                    + "\"kind\":\"이어폰\","
                    + "\"content\":\"경영관과 야외 이동 경로에서 분실했습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/mixed.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"indoorSpots\":[{\"buildingName\":\"경영관\",\"floor\":3,\"sortOrder\":0}],"
                    + "\"outdoorPoints\":[{\"latitude\":37.5441,\"longitude\":127.0759,\"sortOrder\":0}],"
                    + "\"createdAt\":\"2026-05-16T23:10:00\","
                    + "\"updatedAt\":\"2026-05-16T23:10:00\""
                    + "}}";

    public static final String LOST_ITEM_CREATE_400_IMAGE_SIZE =
            "{\"success\":false,\"message\":\"이미지 크기는 10MB 이하여야 합니다.\",\"data\":null,\"errors\":null}";

    public static final String LOST_ITEM_CREATE_400_IMAGE_TYPE =
            "{\"success\":false,\"message\":\"이미지는 JPEG, PNG, WEBP 형식만 업로드할 수 있습니다.\",\"data\":null,\"errors\":null}";

    public static final String LOST_ITEM_CREATE_400_VALIDATION =
            "{\"success\":false,\"message\":\"입력 값을 확인해 주세요.\",\"data\":null,\"errors\":{\"title\":\"제목은 2자 이상 100자 이하여야 합니다.\"}}";

    public static final String LOST_ITEM_CREATE_400_LOCATIONS_REQUIRED =
            "{\"success\":false,\"message\":\"입력 값을 확인해 주세요.\",\"data\":null,\"errors\":{\"indoorSpots\":\"건물 내 위치 또는 실외 경로 점 중 최소 1개 이상 필요합니다.\"}}";

    public static final String LOST_ITEM_CREATE_400_LOCATION_CAMPUS =
            "{\"success\":false,\"message\":\"위치는 건국대학교 서울캠퍼스 경계 안에 있어야 합니다.\",\"data\":null,\"errors\":null}";

    public static final String LOST_ITEM_CREATE_400_LOCATION_BUILDING =
            "{\"success\":false,\"message\":\"등록되지 않은 건물명입니다: 없는건물\",\"data\":null,\"errors\":null}";

    /** PATCH /api/v1/lost-items/{id} */
    public static final String LOST_ITEM_UPDATE_200 =
            "{\"success\":true,\"message\":\"분실물이 수정되었습니다.\",\"data\":{"
                    + "\"id\":1,"
                    + "\"userId\":2,"
                    + "\"userName\":\"김철수\","
                    + "\"title\":\"에어팟 분실 (수정)\","
                    + "\"kind\":\"이어폰\","
                    + "\"content\":\"어제 오후 경영관 4층에서 분실한 것 같습니다.\","
                    + "\"imageUrl\":\"http://localhost:8080/uploads/lost-items/updated.png\","
                    + "\"itemStatus\":\"SEARCHING\","
                    + "\"indoorSpots\":[{\"buildingName\":\"경영관\",\"floor\":4,\"sortOrder\":0}],"
                    + "\"outdoorPoints\":[],"
                    + "\"createdAt\":\"2026-05-16T22:33:09.815988\","
                    + "\"updatedAt\":\"2026-05-17T10:00:00\""
                    + "}}";

    public static final String LOST_ITEM_MODIFY_FORBIDDEN_403 =
            "{\"success\":false,\"message\":\"작성자만 분실물을 수정하거나 삭제할 수 있습니다.\",\"data\":null,\"errors\":null}";

    public static final String LOST_ITEM_MODIFY_CONFLICT_409 =
            "{\"success\":false,\"message\":\"이미 해결 완료된 분실물은 수정·삭제할 수 없습니다.\",\"data\":null,\"errors\":null}";

    public static final String LOST_ITEM_DELETE_200 =
            "{\"success\":true,\"message\":\"분실물이 삭제되었습니다.\",\"data\":null}";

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
                    + "\"userName\":\"김철수\","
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

    public static final String COMMENT_NOT_FOUND_404 =
            "{\"success\":false,\"message\":\"존재하지 않는 댓글입니다.\",\"data\":null,\"errors\":null}";

    public static final String COMMENT_FORBIDDEN_403 =
            "{\"success\":false,\"message\":\"작성자만 댓글을 수정하거나 삭제할 수 있습니다.\",\"data\":null,\"errors\":null}";

    // --- Found item comments ---

    public static final String FOUND_ITEM_COMMENT_LIST_200 =
            "{\"success\":true,\"message\":\"습득물 댓글 목록 조회 성공\",\"data\":["
                    + "{"
                    + "\"id\":1,"
                    + "\"authorUserId\":3,"
                    + "\"authorName\":\"홍길동\","
                    + "\"content\":\"혹시 지갑 안에 학생증 있나요?\","
                    + "\"createdAt\":\"2026-05-16T22:40:00\""
                    + "},"
                    + "{"
                    + "\"id\":2,"
                    + "\"authorUserId\":5,"
                    + "\"authorName\":\"김철수\","
                    + "\"content\":\"네, 학생증 확인했습니다.\","
                    + "\"createdAt\":\"2026-05-16T23:00:00\""
                    + "}"
                    + "]}";

    public static final String FOUND_ITEM_COMMENT_LIST_200_EMPTY =
            "{\"success\":true,\"message\":\"습득물 댓글 목록 조회 성공\",\"data\":[]}";

    public static final String FOUND_ITEM_COMMENT_CREATE_200 =
            "{\"success\":true,\"message\":\"습득물 댓글이 등록되었습니다.\",\"data\":{"
                    + "\"id\":3,"
                    + "\"authorUserId\":3,"
                    + "\"authorName\":\"홍길동\","
                    + "\"content\":\"습득 장소 근처 보관함에 두었습니다.\","
                    + "\"createdAt\":\"2026-05-17T09:00:00\""
                    + "}}";

    public static final String FOUND_ITEM_COMMENT_UPDATE_200 =
            "{\"success\":true,\"message\":\"습득물 댓글이 수정되었습니다.\",\"data\":{"
                    + "\"id\":3,"
                    + "\"authorUserId\":3,"
                    + "\"authorName\":\"홍길동\","
                    + "\"content\":\"습득 장소 근처 분실물 센터에 맡겼습니다.\","
                    + "\"createdAt\":\"2026-05-17T09:00:00\""
                    + "}}";

    public static final String FOUND_ITEM_COMMENT_DELETE_200 =
            "{\"success\":true,\"message\":\"습득물 댓글이 삭제되었습니다.\",\"data\":null}";

    // --- Lost item comments ---

    public static final String LOST_ITEM_COMMENT_LIST_200 =
            "{\"success\":true,\"message\":\"분실물 댓글 목록 조회 성공\",\"data\":["
                    + "{"
                    + "\"id\":1,"
                    + "\"authorUserId\":3,"
                    + "\"authorName\":\"홍길동\","
                    + "\"content\":\"경영관 3층에서 본 적 있어요.\","
                    + "\"createdAt\":\"2026-05-16T22:40:00\""
                    + "}"
                    + "]}";

    public static final String LOST_ITEM_COMMENT_LIST_200_EMPTY =
            "{\"success\":true,\"message\":\"분실물 댓글 목록 조회 성공\",\"data\":[]}";

    public static final String LOST_ITEM_COMMENT_CREATE_200 =
            "{\"success\":true,\"message\":\"분실물 댓글이 등록되었습니다.\",\"data\":{"
                    + "\"id\":2,"
                    + "\"authorUserId\":3,"
                    + "\"authorName\":\"홍길동\","
                    + "\"content\":\"어제 저녁에 경영관 앞에서 봤어요.\","
                    + "\"createdAt\":\"2026-05-17T09:00:00\""
                    + "}}";

    public static final String LOST_ITEM_COMMENT_UPDATE_200 =
            "{\"success\":true,\"message\":\"분실물 댓글이 수정되었습니다.\",\"data\":{"
                    + "\"id\":2,"
                    + "\"authorUserId\":3,"
                    + "\"authorName\":\"홍길동\","
                    + "\"content\":\"어제 저녁 경영관 3층 복도에서 봤어요.\","
                    + "\"createdAt\":\"2026-05-17T09:00:00\""
                    + "}}";

    public static final String LOST_ITEM_COMMENT_DELETE_200 =
            "{\"success\":true,\"message\":\"분실물 댓글이 삭제되었습니다.\",\"data\":null}";
}
