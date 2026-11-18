# 404 Finders API 명세서 (전체)

> **대상:** Android(프론트엔드) 개발팀  
> **API 버전:** v1 (`/api/v1`)  
> **Base URL (로컬):** `http://localhost:8080`  
> **Swagger UI:** `http://{host}:8080/swagger-ui.html`  
> **OpenAPI JSON:** `http://{host}:8080/v3/api-docs`  
> **최종 갱신:** 서버 코드 기준 (Spring Boot 3, Java 21)

> **2026-10-28 비밀번호 재설정 추가:** 신규 API와 Android 작업은 [비밀번호 재설정 연동 명세](android-password-reset.md)를 기준으로 확인합니다. 기존 항목 전체를 이번 작업에서 재검증한 것은 아닙니다.

---

## 목차

1. [서비스 개요](#1-서비스-개요)
2. [API 목록 (32개)](#2-api-목록-32개)
3. [공통 사항](#3-공통-사항)
4. [인증·회원 (Auth / User)](#4-인증회원-auth--user)
5. [습득물 (Found Item)](#5-습득물-found-item)
6. [습득물 댓글](#6-습득물-댓글)
7. [분실물 (Lost Item)](#7-분실물-lost-item)
8. [분실물 댓글](#8-분실물-댓글)
9. [위치 매칭 API](#9-위치-매칭-api)
10. [정적 리소스](#10-정적-리소스)
11. [Android 구현 가이드](#11-android-구현-가이드)
12. [데이터 모델 참조](#12-데이터-모델-참조)

---

## 1. 서비스 개요

건국대학교 서울캠퍼스 내 **분실물·습득물** 등록·조회·매칭 서비스입니다.

| 항목 | 내용 |
|------|------|
| 인증 | JWT Bearer (`Authorization: Bearer {accessToken}`) |
| 응답 형식 | JSON, 공통 래퍼 `ApiResponse<T>` |
| 파일 업로드 | `multipart/form-data` (`request` JSON 파트 + `image` 파일 파트) |
| 목록 API | **페이지네이션 없음** — `SEARCHING` 상태 전건, `createdAt` 내림차순 |
| 매칭 API | 비동기 계산, **폴링** 필요 (202 / 200 / 503) |
| 건물명 | 서버 캠퍼스 DB 기준 (`konkuk_buildings_full_coordinates.json`) |

---

## 2. API 목록 (32개)

| # | Method | Path | 인증 | 설명 |
|---|--------|------|:----:|------|
| 1 | POST | `/api/v1/auth/email/send` | X | 이메일 인증번호 발송 |
| 2 | POST | `/api/v1/auth/join` | X | 회원가입 |
| 3 | POST | `/api/v1/auth/login` | X | 로그인 |
| 4 | POST | `/api/v1/auth/reissue` | X | 토큰 재발급 |
| 5 | POST | `/api/v1/auth/logout` | O | 로그아웃 |
| 6 | DELETE | `/api/v1/auth/withdraw` | O | 회원 탈퇴 |
| 7 | GET | `/api/v1/users/me` | O | 내 정보 조회 |
| 8 | GET | `/api/v1/found-items` | X | 습득물 목록 (전체/건물별) |
| 9 | GET | `/api/v1/found-items/{id}` | X | 습득물 상세 |
| 10 | POST | `/api/v1/found-items` | O | 습득물 등록 |
| 11 | GET | `/api/v1/found-items/{id}/matches` | X | 습득물 매칭 후보 |
| 12 | PATCH | `/api/v1/found-items/{id}` | O | 습득물 수정 |
| 13 | DELETE | `/api/v1/found-items/{id}` | O | 습득물 삭제 |
| 14 | PATCH | `/api/v1/found-items/{id}/status` | O | 습득물 반환 완료 |
| 15 | GET | `/api/v1/found-items/{foundItemId}/comments` | X | 습득물 댓글 목록 |
| 16 | POST | `/api/v1/found-items/{foundItemId}/comments` | O | 습득물 댓글 작성 |
| 17 | PATCH | `/api/v1/found-items/{foundItemId}/comments/{commentId}` | O | 습득물 댓글 수정 |
| 18 | DELETE | `/api/v1/found-items/{foundItemId}/comments/{commentId}` | O | 습득물 댓글 삭제 |
| 19 | GET | `/api/v1/lost-items` | X | 분실물 목록 |
| 20 | GET | `/api/v1/lost-items/{id}` | X | 분실물 상세 |
| 21 | POST | `/api/v1/lost-items` | O | 분실물 등록 |
| 22 | GET | `/api/v1/lost-items/{id}/matches` | X | 분실물 매칭 후보 |
| 23 | PATCH | `/api/v1/lost-items/{id}` | O | 분실물 수정 |
| 24 | DELETE | `/api/v1/lost-items/{id}` | O | 분실물 삭제 |
| 25 | PATCH | `/api/v1/lost-items/{id}/status` | O | 분실물 해결 완료 |
| 26 | GET | `/api/v1/lost-items/{lostItemId}/comments` | X | 분실물 댓글 목록 |
| 27 | POST | `/api/v1/lost-items/{lostItemId}/comments` | O | 분실물 댓글 작성 |
| 28 | PATCH | `/api/v1/lost-items/{lostItemId}/comments/{commentId}` | O | 분실물 댓글 수정 |
| 29 | DELETE | `/api/v1/lost-items/{lostItemId}/comments/{commentId}` | O | 분실물 댓글 삭제 |
| 30 | POST | `/api/v1/auth/password-reset/request` | X | 재설정 인증번호 발송 접수 |
| 31 | POST | `/api/v1/auth/password-reset/verify` | X | 인증번호 검증 및 일회용 resetToken 발급 |
| 32 | POST | `/api/v1/auth/password-reset/confirm` | X | 새 비밀번호 확정 및 기존 Refresh Token 폐기 |

**인증 범례:** O = JWT Access Token 필수, X = 불필요

> `GET /api/v1/found-items/**`, `GET /api/v1/lost-items/**` 패턴은 **댓글 목록·매칭 조회**까지 인증 없이 허용됩니다.  
> 댓글 **작성/수정/삭제**, 물품 **등록/수정/삭제/상태변경**은 JWT가 필요합니다.

---

## 3. 공통 사항

### 3.1 HTTP 헤더

| 용도 | 헤더 |
|------|------|
| JSON API | `Content-Type: application/json` |
| 인증 필요 API | `Authorization: Bearer {accessToken}` |
| multipart | `Content-Type: multipart/form-data` (Retrofit/OkHttp가 boundary 자동 설정) |

### 3.2 공통 응답 래퍼 `ApiResponse<T>`

모든 비즈니스 API(대부분의 200/400/404/409 등)는 아래 구조입니다.

| 필드 | 타입 | 설명 |
|------|------|------|
| `success` | boolean | `true` = 성공, `false` = 실패 |
| `message` | string | 사용자용 메시지 (API별 고정 문구) |
| `data` | T \| null | 성공 시 페이로드 |
| `errors` | object \| null | 필드 검증 오류 (`필드경로`: `메시지`) |

`errors`, `data`가 `null`이면 JSON에서 **생략**됩니다.

**성공 예시:**

```json
{
  "success": true,
  "message": "로그인 성공",
  "data": { }
}
```

**실패 예시 (단일 메시지):**

```json
{
  "success": false,
  "message": "비밀번호가 일치하지 않습니다.",
  "data": null,
  "errors": null
}
```

**실패 예시 (필드 검증):**

```json
{
  "success": false,
  "message": "입력 값을 확인해 주세요.",
  "data": null,
  "errors": {
    "title": "제목은 2자 이상 100자 이하여야 합니다.",
    "location.floor": "층수는 0일 수 없습니다."
  }
}
```

### 3.3 인증 실패 403 — 두 가지 형식

Android는 **반드시 분기**해야 합니다.

#### (A) Spring Security 미인증 (JWT 없음·만료·Access Token 아님)

- **HTTP:** `403 Forbidden`
- **본문:** `ApiResponse` **아님**

```json
{
  "timestamp": "2026-05-22T10:00:00.000+00:00",
  "status": 403,
  "error": "Forbidden",
  "path": "/api/v1/found-items/1"
}
```

→ 로그인 화면으로 이동, Refresh Token으로 재발급 시도

#### (B) 애플리케이션 403 (작성자 불일치 등)

- **HTTP:** `403 Forbidden`
- **본문:** `ApiResponse` 형식

```json
{
  "success": false,
  "message": "작성자만 습득물을 수정하거나 삭제할 수 있습니다.",
  "data": null,
  "errors": null
}
```

### 3.4 JWT 토큰

| 항목 | 값 |
|------|-----|
| Access Token 유효기간 | **3600초 (1시간)** |
| Refresh Token 유효기간 | **1209600초 (14일)** |
| Access Token claim | `sub` = 이메일, `token_type` = `ACCESS` |
| Refresh Token claim | `sub` = 이메일, `token_type` = `REFRESH` |
| Refresh 저장 | Redis `RT:{email}` (14일 TTL) |

**토큰 사용 규칙:**

- API 호출: **Access Token**만 `Authorization` 헤더에 사용
- `/auth/reissue`: **Refresh Token**만 body에 전송
- 로그아웃: 서버는 Redis의 Refresh만 삭제 → **클라이언트에서 Access Token도 폐기** 필요

### 3.5 열거형 (Enum)

#### `itemStatus` (습득물·분실물)

| 값 | 의미 | 목록 API |
|----|------|----------|
| `SEARCHING` | 찾는 중 / 미반환 | **포함** |
| `RETURNED` | 반환·해결 완료 | **제외** |

#### `locationType` (습득물)

| 값 | 의미 | 사용 필드 |
|----|------|-----------|
| `INDOOR` | 건물 내부 | `buildingName`, `floor` |
| `OUTDOOR` | 실외 | `latitude`, `longitude` |

#### `status` (매칭 API `data.status`)

| 값 | HTTP | `success` | 설명 |
|----|------|-----------|------|
| `CALCULATING` | **202** | true | 계산 중 → 폴링 계속 |
| `COMPLETED` | **200** | true | 완료, `matches` 사용 |
| `FAILED` | **503** | true | 실패 → 재시도 후 재호출 |

### 3.6 multipart/form-data 규약

물품 **등록·수정** API 공통:

| Part | Content-Type | 습득물 등록 | 습득물 수정 | 분실물 등록 | 분실물 수정 |
|------|--------------|:-----------:|:-----------:|:-----------:|:-----------:|
| `request` | `application/json` | **필수** | **필수** | **필수** | **필수** |
| `image` | image/jpeg, png, webp | **필수** | 선택 | 선택 | 선택 |

**이미지 제약 (전송 시에만 검사):**

- MIME: `image/jpeg`, `image/png`, `image/webp`
- 최대 크기: **10MB**

**Retrofit 예시 (Kotlin):**

```kotlin
@Multipart
@POST("api/v1/found-items")
suspend fun createFoundItem(
    @Part("request") request: RequestBody,  // application/json
    @Part image: MultipartBody.Part
): ApiResponse<FoundItemResponse>
```

`request` RequestBody 생성:

```kotlin
val json = gson.toJson(createRequest).toRequestBody("application/json".toMediaType())
```

### 3.7 HTTP 상태 코드 요약

| 코드 | 용도 |
|------|------|
| 200 | 일반 성공, 매칭 `COMPLETED` |
| 202 | 매칭 `CALCULATING` |
| 400 | 검증 실패, 비즈니스 오류 |
| 403 | 미인증(Spring) 또는 작성자 불일치(ApiResponse) |
| 404 | 리소스 없음 |
| 409 | 이미 `RETURNED` 상태에서 중복 상태 변경 (`PATCH .../status`) |
| 503 | 매칭 `FAILED` (`success: true` 유지) |
| 500 | 서버 내부 오류 |

### 3.8 날짜·시간 형식

`createdAt`, `updatedAt` 등은 **ISO-8601 로컬 datetime** 문자열입니다.

예: `"2026-05-16T22:33:09.815988"`

Android 파싱: `LocalDateTime` 또는 `Instant` 파서 설정 시 timezone 주의.

---

## 4. 인증·회원 (Auth / User)

### 4.1 이메일 인증번호 발송

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/auth/email/send` |
| **인증** | 없음 |
| **Content-Type** | (query only) |

**Query Parameters**

| 이름 | 타입 | 필수 | 설명 | 예시 |
|------|------|:----:|------|------|
| `email` | string | O | `@konkuk.ac.kr` 이메일 | `hong@konkuk.ac.kr` |

**성공 (200)**

```json
{
  "success": true,
  "message": "인증번호가 발송되었습니다.",
  "data": null
}
```

- 인증번호: **6자리**, Redis **5분** TTL
- 동일 이메일 재발송 시 기존 코드 덮어씀

**실패 (400)**

```json
{
  "success": false,
  "message": "요청을 처리할 수 없습니다.",
  "data": null,
  "errors": null
}
```

---

### 4.2 회원가입

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/auth/join` |
| **인증** | 없음 |
| **Content-Type** | `application/json` |

**Request Body (`UserJoinRequest`)**

| 필드 | 타입 | 필수 | 검증 |
|------|------|:----:|------|
| `email` | string | O | `@konkuk.ac.kr`만 (`^[A-Za-z0-9._%+-]+@konkuk\.ac\.kr$`) |
| `authCode` | string | O | 발송 API로 받은 6자리 |
| `password` | string | O | 6자 이상, 영문+숫자 각 1자 이상 (`^(?=.*[A-Za-z])(?=.*\d)[A-Za-z\d]{6,}$`) |
| `name` | string | O | 한글 2~5자 (`^[가-힣]{2,5}$`) |

**Request 예시**

```json
{
  "email": "hong@konkuk.ac.kr",
  "authCode": "482913",
  "password": "finders1",
  "name": "홍길동"
}
```

**성공 (200)**

```json
{
  "success": true,
  "message": "회원가입이 완료되었습니다.",
  "data": null
}
```

**실패 (400) — 대표 메시지**

| message | 조건 |
|---------|------|
| `인증번호가 일치하지 않거나 만료되었습니다.` | authCode 불일치/만료 |
| `이미 가입된 이메일입니다.` | 중복 가입 |
| `입력 값을 확인해 주세요.` | Bean Validation (`errors` 참고) |

---

### 4.3 로그인

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/auth/login` |
| **인증** | 없음 |

**Request Body (`LoginRequest`)**

| 필드 | 타입 | 필수 |
|------|------|:----:|
| `email` | string | O |
| `password` | string | O |

**성공 (200)**

```json
{
  "success": true,
  "message": "로그인 성공",
  "data": {
    "accessToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...",
    "refreshToken": "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9..."
  }
}
```

**실패 (400)**

| message |
|---------|
| `가입되지 않은 이메일입니다.` |
| `비밀번호가 일치하지 않습니다.` |
| `입력 값을 확인해 주세요.` (+ `errors`) |

---


**정지 계정 (403)** — 비밀번호 검증 후 `data.suspended=true`와 5분짜리 `withdrawalToken`만 반환합니다. 일반 로그인 토큰은 발급하지 않습니다. 앱은 탈퇴 안내를 표시합니다. [응답 예시와 정책](member-withdrawal.md)을 참고하세요.

### 4.4 토큰 재발급

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/auth/reissue` |
| **인증** | 없음 |

**Request Body (`ReissueRequest`)**

| 필드 | 타입 | 필수 |
|------|------|:----:|
| `refreshToken` | string | O |

**성공 (200)** — 응답 형식은 로그인과 동일 (`LoginResponse`)

**실패 (400)**

| message |
|---------|
| `유효하지 않은 리프레시 토큰입니다.` |
| `리프레시 토큰만 재발급에 사용할 수 있습니다.` |
| `리프레시 토큰이 만료되었거나 유효하지 않습니다.` |

> 재발급 성공 시 **Access·Refresh 모두 새로 발급**됩니다. 기존 Refresh는 무효화됩니다.

---

### 4.5 로그아웃

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/auth/logout` |
| **인증** | JWT **필수** |
| **Request Body** | 없음 |

**성공 (200)**

```json
{
  "success": true,
  "message": "로그아웃되었습니다.",
  "data": null
}
```

---

### 4.6 회원 탈퇴

| 항목 | 값 |
|------|-----|
| **Method / URL** | `DELETE /api/v1/auth/withdraw` |
| **인증** | JWT **필수** |
| **Request Body** | 없음 (JWT의 이메일과 `user_id`로 본인 확인) |

**성공 (200)**

```json
{
  "success": true,
  "message": "사용자 탈퇴 및 데이터 삭제가 완료되었습니다.",
  "data": null
}
```

**실패 (403)** — 토큰 누락·만료, 탈퇴 전용 토큰의 잘못된 사용, 삭제된 계정 또는 회원 ID 불일치 시 거부합니다. 이미 탈퇴된 ID에 대한 서비스 내부 재시도는 새 계정을 삭제하지 않습니다.

---

이용 정지·게시글 상태·채팅 여부와 관계없이 본인 인증 후 탈퇴할 수 있습니다. 작성 게시글·댓글은 삭제하고 채팅·신고 기록은 탈퇴 사용자로 보존합니다. 같은 이메일로 재가입하면 새 회원 ID를 발급합니다. 일반 Access Token 또는 정지 로그인에서 받은 5분짜리 탈퇴 전용 토큰을 사용합니다. 이미지·Redis 정리는 커밋 후 재시도합니다.

정지 로그인 응답과 토큰 변경·배포 주의사항: [회원 탈퇴 정책](member-withdrawal.md).

### 4.7 내 정보 조회

| 항목 | 값 |
|------|-----|
| **Method / URL** | `GET /api/v1/users/me` |
| **인증** | JWT **필수** |

**성공 (200)**

```json
{
  "success": true,
  "message": "사용자 정보 조회 성공",
  "data": {
    "email": "student@konkuk.ac.kr",
    "name": "홍길동",
    "foundItemCount": 2,
    "lostItemCount": 1
  }
}
```

**`data` 스키마 (`UserMeResponse`)**

| 필드 | 타입 | 설명 |
|------|------|------|
| `email` | string | 가입 이메일 |
| `name` | string | 사용자 이름 |
| `foundItemCount` | int | 본인이 등록한 습득물 전체 개수 (`SEARCHING`·`RETURNED` 포함) |
| `lostItemCount` | int | 본인이 등록한 분실물 전체 개수 (`SEARCHING`·`RETURNED` 포함) |

> `foundItemCount` / `lostItemCount`는 각각 `GET /api/v1/users/me/found-items`, `GET /api/v1/users/me/lost-items`의 `data.count`와 동일한 기준입니다.

---

## 5. 습득물 (Found Item)

### 5.1 습득물 목록 조회

| 항목 | 값 |
|------|-----|
| **Method / URL** | `GET /api/v1/found-items` |
| **인증** | 없음 |
| **정렬** | `createdAt` **내림차순** |
| **필터** | `itemStatus = SEARCHING` 만 |

**Query Parameters**

| 이름 | 타입 | 필수 | 설명 |
|------|------|:----:|------|
| `buildingName` | string | X | 지정 시 해당 건물 귀속 습득물만. 생략 시 전체 |

**건물 귀속 규칙 (등록 시 서버 계산, `associatedBuildingNames`):**

- **INDOOR:** 습득 건물 1개
- **OUTDOOR:** 건물 폴리곤 경계 **50m 이내** 건물 전부. 없으면 **가장 가까운 건물 1개**

**성공 (200) — 전체**

```json
{
  "success": true,
  "message": "습득물 목록 조회 성공",
  "data": [
    {
      "id": 1,
      "title": "야외 습득 테스트",
      "kind": "지갑",
      "imageUrl": "http://localhost:8080/uploads/found-items/example.png",
      "itemStatus": "SEARCHING",
      "locationType": "OUTDOOR",
      "associatedBuildingNames": ["행정관", "언어교육원"],
      "createdAt": "2026-05-16T22:33:09.815988"
    }
  ]
}
```

**성공 (200) — 건물별** (`?buildingName=행정관`)

- `message`: `"건물별 습득물 목록 조회 성공"`

**실패 (400) — 미등록 건물**

```json
{
  "success": false,
  "message": "등록되지 않은 건물명입니다: 없는건물",
  "data": null,
  "errors": null
}
```

**`data[]` 스키마 (`FoundItemSummaryResponse`)**

| 필드 | 타입 | 설명 |
|------|------|------|
| `id` | long | PK |
| `title` | string | 제목 |
| `kind` | string | 분류 |
| `imageUrl` | string | 이미지 URL |
| `itemStatus` | string | 목록에서는 항상 `SEARCHING` |
| `locationType` | string | `INDOOR` \| `OUTDOOR` |
| `associatedBuildingNames` | string[] | 지도 건물 필터용 |
| `createdAt` | string | 등록 시각 |

---

### 5.2 습득물 상세 조회

| 항목 | 값 |
|------|-----|
| **Method / URL** | `GET /api/v1/found-items/{id}` |
| **인증** | 없음 |

**Path Parameters:** `id` (long)

**성공 (200) — INDOOR 예시**

```json
{
  "success": true,
  "message": "습득물 상세 조회 성공",
  "data": {
    "id": 1,
    "userId": 4,
    "title": "검은 지갑 습득",
    "kind": "지갑",
    "content": "행정관 1층 로비에서 검은색 지갑을 주웠습니다.",
    "imageUrl": "http://localhost:8080/uploads/found-items/example.png",
    "itemStatus": "SEARCHING",
    "locationType": "INDOOR",
    "buildingName": "행정관",
    "floor": 1,
    "latitude": null,
    "longitude": null,
    "associatedBuildingNames": ["행정관"],
    "createdAt": "2026-05-14T23:27:58.229208",
    "updatedAt": "2026-05-14T23:27:58.229208"
  }
}
```

**성공 (200) — OUTDOOR:** `buildingName`, `floor` = null / `latitude`, `longitude` 사용

**실패 (404)**

```json
{
  "success": false,
  "message": "존재하지 않는 습득물입니다.",
  "data": null,
  "errors": null
}
```

---

### 5.3 습득물 등록

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/found-items` |
| **인증** | JWT **필수** |
| **Content-Type** | `multipart/form-data` |

**Form Parts:** `request` (JSON, 필수), `image` (파일, **필수**)

**`request` JSON (`FoundItemCreateRequest`)**

| 필드 | 타입 | 필수 | 검증 |
|------|------|:----:|------|
| `title` | string | O | 2~100자 |
| `kind` | string | O | 1~50자 |
| `content` | string | O | 5~2000자 |
| `location` | object | O | `FoundItemLocationRequest` |

**`location` (`FoundItemLocationRequest`)**

| 필드 | INDOOR | OUTDOOR |
|------|--------|---------|
| `type` | `INDOOR` | `OUTDOOR` |
| `buildingName` | **필수**, 등록된 건물명 | **금지** |
| `floor` | **필수**, 0 불가, -1=지하1층 | **금지** |
| `latitude` | **금지** | **필수**, -90~90, 캠퍼스 내 |
| `longitude` | **금지** | **필수**, -180~180, 캠퍼스 내 |

**Request 예시 — INDOOR**

```json
{
  "title": "검은 지갑 습득",
  "kind": "지갑",
  "content": "행정관 1층 로비에서 검은색 지갑을 주웠습니다.",
  "location": {
    "type": "INDOOR",
    "buildingName": "행정관",
    "floor": 1
  }
}
```

**Request 예시 — OUTDOOR**

```json
{
  "title": "야외 습득 테스트",
  "kind": "지갑",
  "content": "행정관 서쪽 야외에서 습득했습니다.",
  "location": {
    "type": "OUTDOOR",
    "latitude": 37.5429,
    "longitude": 127.0751
  }
}
```

**성공 (200)**

```json
{
  "success": true,
  "message": "습득물이 등록되었습니다.",
  "data": { }
}
```

`data`는 `FoundItemResponse` (상세와 동일 스키마).

**등록 후:** 서버가 비동기로 **매칭 job** 시작 → [9. 위치 매칭 API](#9-위치-매칭-api) 폴링

**실패 (400) — 대표 메시지**

| message |
|---------|
| `습득물 사진은 필수입니다.` |
| `이미지 크기는 10MB 이하여야 합니다.` |
| `이미지는 JPEG, PNG, WEBP 형식만 업로드할 수 있습니다.` |
| `위치는 건국대학교 서울캠퍼스 경계 안에 있어야 합니다.` |
| `등록되지 않은 건물명입니다: {건물명}` |
| `입력 값을 확인해 주세요.` (+ `errors`) |

---

### 5.4 습득물 수정

| 항목 | 값 |
|------|-----|
| **Method / URL** | `PATCH /api/v1/found-items/{id}` |
| **인증** | JWT **필수** |
| **Content-Type** | `multipart/form-data` |

**비즈니스 규칙**

| 규칙 | 내용 |
|------|------|
| 작성자 | JWT 이메일 = 등록자만 |
| 상태 | `SEARCHING`·`RETURNED` 모두 수정 가능 (`itemStatus`는 유지) |
| 이미지 | `image` 미전송 → 기존 URL 유지. 전송 시 교체·기존 파일 삭제 |
| 위치 | `location` 전체 교체, `associatedBuildingNames` 재계산 |
| 매칭 | `SEARCHING` 상태에서만 수정 후 매칭 job **재계산** |

**Form Parts:** `request` (JSON, 필수), `image` (선택)

**`request` JSON (`FoundItemUpdateRequest`)** — 필드·검증은 등록과 동일

**성공 (200)**

```json
{
  "success": true,
  "message": "습득물이 수정되었습니다.",
  "data": { }
}
```

**실패**

| HTTP | message |
|------|---------|
| 403 | `작성자만 습득물을 수정하거나 삭제할 수 있습니다.` |
| 404 | `존재하지 않는 습득물입니다.` |

---

### 5.5 습득물 삭제

| 항목 | 값 |
|------|-----|
| **Method / URL** | `DELETE /api/v1/found-items/{id}` |
| **인증** | JWT **필수** |

**규칙:** 작성자만, `SEARCHING`·`RETURNED` 모두 삭제 가능

**연쇄 삭제:** 이미지 파일 → 댓글 전체 → 매칭 job(Redis) → 습득물 엔티티

**성공 (200)**

```json
{
  "success": true,
  "message": "습득물이 삭제되었습니다.",
  "data": null
}
```

---

### 5.6 습득물 반환 완료

| 항목 | 값 |
|------|-----|
| **Method / URL** | `PATCH /api/v1/found-items/{id}/status` |
| **인증** | JWT **필수** |
| **Request Body** | 없음 |

**동작:** `SEARCHING` → `RETURNED` (작성자만)

**성공 (200)**

```json
{
  "success": true,
  "message": "습득물이 반환 완료 처리되었습니다.",
  "data": { }
}
```

`data.itemStatus` = `"RETURNED"`

**실패 (409)**

```json
{
  "success": false,
  "message": "이미 반환 완료된 습득물입니다.",
  "data": null,
  "errors": null
}
```

---

## 6. 습득물 댓글

Base path: `/api/v1/found-items/{foundItemId}/comments`

### 6.1 댓글 목록 조회

| 항목 | 값 |
|------|-----|
| **Method / URL** | `GET /api/v1/found-items/{foundItemId}/comments` |
| **인증** | 없음 |
| **정렬** | `createdAt` **오름차순** |

**성공 (200)**

```json
{
  "success": true,
  "message": "습득물 댓글 목록 조회 성공",
  "data": [
    {
      "id": 1,
      "authorUserId": 2,
      "authorName": "홍길동",
      "content": "제 지갑 같아요. 연락 부탁드립니다.",
      "createdAt": "2026-05-17T10:00:00"
    }
  ]
}
```

**`FoundItemCommentResponse`**

| 필드 | 타입 | 설명 |
|------|------|------|
| `id` | long | 댓글 ID |
| `authorUserId` | long | 작성자 사용자 ID |
| `authorName` | string | 작성자 이름 |
| `content` | string | 내용 |
| `createdAt` | string | 작성 시각 |

---

### 6.2 댓글 작성

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/found-items/{foundItemId}/comments` |
| **인증** | JWT **필수** |
| **Content-Type** | `application/json` |

**Request Body (`FoundItemCommentCreateRequest`)**

| 필드 | 타입 | 필수 | 검증 |
|------|------|:----:|------|
| `content` | string | O | 1~1000자 |

**성공 (200)**

```json
{
  "success": true,
  "message": "습득물 댓글이 등록되었습니다.",
  "data": {
    "id": 2,
    "authorUserId": 3,
    "authorName": "김철수",
    "content": "연락 주세요.",
    "createdAt": "2026-05-17T11:00:00"
  }
}
```

---

### 6.3 댓글 수정

| 항목 | 값 |
|------|-----|
| **Method / URL** | `PATCH /api/v1/found-items/{foundItemId}/comments/{commentId}` |
| **인증** | JWT **필수** |

**Request Body (`FoundItemCommentUpdateRequest`)**

| 필드 | 타입 | 필수 | 검증 |
|------|------|:----:|------|
| `content` | string | O | 1~1000자 |

**성공 (200)** — `message`: `"습득물 댓글이 수정되었습니다."`

**실패**

| HTTP | message |
|------|---------|
| 403 | `작성자만 댓글을 수정하거나 삭제할 수 있습니다.` |
| 404 | `존재하지 않는 댓글입니다.` |

---

### 6.4 댓글 삭제

| 항목 | 값 |
|------|-----|
| **Method / URL** | `DELETE /api/v1/found-items/{foundItemId}/comments/{commentId}` |
| **인증** | JWT **필수** |

**성공 (200)**

```json
{
  "success": true,
  "message": "습득물 댓글이 삭제되었습니다.",
  "data": null
}
```

---

## 7. 분실물 (Lost Item)

습득물과 대칭 구조입니다. 차이점만 강조합니다.

### 7.1 분실물 목록 조회

| 항목 | 값 |
|------|-----|
| **Method / URL** | `GET /api/v1/lost-items` |
| **인증** | 없음 |
| **Query** | 없음 (건물별 필터 **없음**) |
| **정렬/필터** | `SEARCHING`, `createdAt` 내림차순 |

**성공 (200)**

```json
{
  "success": true,
  "message": "분실물 목록 조회 성공",
  "data": [
    {
      "id": 1,
      "title": "에어팟 분실했습니다..",
      "kind": "이어폰",
      "imageUrl": "http://localhost:8080/uploads/lost-items/example.png",
      "itemStatus": "SEARCHING",
      "createdAt": "2026-05-16T22:33:09.815988"
    }
  ]
}
```

**`LostItemSummaryResponse`:** `id`, `title`, `kind`, `imageUrl`, `itemStatus`, `createdAt`

---

### 7.2 분실물 상세 조회

| 항목 | 값 |
|------|-----|
| **Method / URL** | `GET /api/v1/lost-items/{id}` |
| **인증** | 없음 |

**성공 (200) — `LostItemResponse`**

```json
{
  "success": true,
  "message": "분실물 상세 조회 성공",
  "data": {
    "id": 1,
    "userId": 2,
    "title": "에어팟 분실",
    "kind": "이어폰",
    "content": "경영관 4층에서 분실한 것 같습니다.",
    "imageUrl": "http://localhost:8080/uploads/lost-items/example.png",
    "itemStatus": "SEARCHING",
    "indoorSpots": [
      {
        "buildingName": "경영관",
        "floor": 4,
        "sortOrder": 0
      }
    ],
    "outdoorPoints": [],
    "createdAt": "2026-05-16T22:33:09.815988",
    "updatedAt": "2026-05-16T22:33:09.815988"
  }
}
```

| 필드 | 설명 |
|------|------|
| `indoorSpots[]` | `buildingName`, `floor`, `sortOrder` (0부터) |
| `outdoorPoints[]` | `latitude`, `longitude`, `sortOrder` |
| `imageUrl` | 없으면 `null` |

---

### 7.3 분실물 등록

| 항목 | 값 |
|------|-----|
| **Method / URL** | `POST /api/v1/lost-items` |
| **인증** | JWT **필수** |
| **Content-Type** | `multipart/form-data` |

**Form Parts:** `request` (필수), `image` (**선택**)

**`request` JSON (`LostItemCreateRequest`)**

| 필드 | 타입 | 필수 | 검증 |
|------|------|:----:|------|
| `title` | string | O | 2~100자 |
| `kind` | string | O | 1~50자 |
| `content` | string | O | 5~2000자 |
| `indoorSpots` | array | △ | 최대 **3**개 |
| `outdoorPoints` | array | △ | 최대 **10**개 |

**△ 위치 규칙:** `indoorSpots`와 `outdoorPoints` **합쳐 최소 1개** 이상 필요

**`indoorSpots[]` 요소 (`LostItemIndoorRequest`)**

| 필드 | 필수 | 검증 |
|------|:----:|------|
| `buildingName` | O | 등록된 캠퍼스 건물명 |
| `floor` | O | 0 불가 |

**`outdoorPoints[]` 요소 (`LostItemOutdoorRequest`)**

| 필드 | 필수 | 검증 |
|------|:----:|------|
| `latitude` | O | -90~90, 캠퍼스 내 |
| `longitude` | O | -180~180, 캠퍼스 내 |

> 요청 JSON에 `sortOrder`는 **포함하지 않음**. 서버가 배열 인덱스로 부여.

**Request 예시 — 실내 + 실외 혼합**

```json
{
  "title": "에어팟 분실",
  "kind": "이어폰",
  "content": "경영관과 야외 이동 경로에서 분실했습니다.",
  "indoorSpots": [
    { "buildingName": "경영관", "floor": 3 }
  ],
  "outdoorPoints": [
    { "latitude": 37.5441, "longitude": 127.0759 }
  ]
}
```

**성공 (200)** — `message`: `"분실물이 등록되었습니다."`

**실패 (400) — 위치 미입력**

```json
{
  "success": false,
  "message": "입력 값을 확인해 주세요.",
  "data": null,
  "errors": {
    "indoorSpots": "건물 내 위치 또는 실외 경로 점 중 최소 1개 이상 필요합니다."
  }
}
```

---

### 7.4 분실물 수정

| 항목 | 값 |
|------|-----|
| **Method / URL** | `PATCH /api/v1/lost-items/{id}` |
| **인증** | JWT **필수** |

**`request` (`LostItemUpdateRequest`)** — 등록과 동일 필드·검증

**위치:** `indoorSpots`·`outdoorPoints` **전체 교체** (기존 삭제 후 재등록)

**규칙:** 작성자만, `SEARCHING`·`RETURNED` 모두 수정 가능 (`itemStatus`는 유지). `SEARCHING` 상태에서만 수정 후 매칭 job 재계산.

**성공 (200)** — `message`: `"분실물이 수정되었습니다."`

**실패**

| HTTP | message |
|------|---------|
| 403 | `작성자만 분실물을 수정하거나 삭제할 수 있습니다.` |
| 404 | `존재하지 않는 분실물입니다.` |

---

### 7.5 분실물 삭제

| 항목 | 값 |
|------|-----|
| **Method / URL** | `DELETE /api/v1/lost-items/{id}` |
| **인증** | JWT **필수** |

**규칙:** 작성자만, `SEARCHING`·`RETURNED` 모두 삭제 가능

**성공 (200)**

```json
{
  "success": true,
  "message": "분실물이 삭제되었습니다.",
  "data": null
}
```

---

### 7.6 분실물 해결 완료

| 항목 | 값 |
|------|-----|
| **Method / URL** | `PATCH /api/v1/lost-items/{id}/status` |
| **인증** | JWT **필수** |

**동작:** `SEARCHING` → `RETURNED`

**성공 (200)** — `message`: `"분실물이 해결 완료 처리되었습니다."`

**실패 (409)** — `message`: `"이미 해결 완료된 분실물입니다."`

---

## 8. 분실물 댓글

습득물 댓글과 **완전 대칭**입니다.

| API | Method | Path |
|-----|--------|------|
| 목록 | GET | `/api/v1/lost-items/{lostItemId}/comments` |
| 작성 | POST | `/api/v1/lost-items/{lostItemId}/comments` |
| 수정 | PATCH | `/api/v1/lost-items/{lostItemId}/comments/{commentId}` |
| 삭제 | DELETE | `/api/v1/lost-items/{lostItemId}/comments/{commentId}` |

- 목록 GET: **인증 불필요**, `createdAt` 오름차순
- DTO: `LostItemCommentCreateRequest`, `LostItemCommentUpdateRequest`, `LostItemCommentResponse` (필드 동일)
- `content`: 1~1000자
- 성공 메시지: `"분실물 댓글 목록 조회 성공"`, `"분실물 댓글이 등록되었습니다."` 등
- 404: `"존재하지 않는 분실물입니다."` (습득물 없음) / `"존재하지 않는 댓글입니다."`
- 403: `"작성자만 댓글을 수정하거나 삭제할 수 있습니다."`

---

## 9. 위치 매칭 API

등록·수정 직후 서버가 **비동기**로 위치 기반 매칭을 계산합니다. 클라이언트는 `GET .../matches`를 **폴링**합니다.

### 9.1 습득물 매칭 후보

| 항목 | 값                                      |
|------|----------------------------------------|
| **Method / URL** | `GET /api/v1/found-items/{id}/matches` |
| **인증** | 없음                                     |
| **후보 상한** | **10건** (`locationScore` 내림차순)         |

**응답 `data` (`FoundItemMatchesResult`)**

| 필드 | 타입 | 설명 |
|------|------|------|
| `status` | string | `CALCULATING` \| `COMPLETED` \| `FAILED` |
| `matches` | array | `COMPLETED`일 때만 의미. 그 외 빈 배열 `[]` |

**`matches[]` 요소 (`LostItemMatchResponse`)**

| 필드 | 타입 | 설명 |
|------|------|------|
| `locationScore` | number | 0.0~1.0 위치 유사도 |
| `lostItem` | object | `LostItemSummaryResponse` |

#### HTTP 분기

| status | HTTP | message | Android 동작 |
|--------|------|---------|----------------|
| `CALCULATING` | **202** | `매칭 결과를 계산 중입니다.` | 1~2초 후 재요청 |
| `COMPLETED` | **200** | `습득물 위치 매칭 후보 조회 성공` | `matches` UI 표시 |
| `FAILED` | **503** | `매칭 계산에 실패했습니다. 잠시 후 다시 시도해 주세요.` | 재시도 (서버도 재시도 중) |

**성공 (200) — 후보 있음**

```json
{
  "success": true,
  "message": "습득물 위치 매칭 후보 조회 성공",
  "data": {
    "status": "COMPLETED",
    "matches": [
      {
        "locationScore": 0.82,
        "lostItem": {
          "id": 3,
          "title": "검은 지갑 분실",
          "kind": "지갑",
          "imageUrl": "http://localhost:8080/uploads/lost-items/example.png",
          "itemStatus": "SEARCHING",
          "createdAt": "2026-05-15T10:00:00"
        }
      }
    ]
  }
}
```

**계산 중 (202)**

```json
{
  "success": true,
  "message": "매칭 결과를 계산 중입니다.",
  "data": {
    "status": "CALCULATING",
    "matches": []
  }
}
```

**실패 (503)** — `success`는 **true**

```json
{
  "success": true,
  "message": "매칭 계산에 실패했습니다. 잠시 후 다시 시도해 주세요.",
  "data": {
    "status": "FAILED",
    "matches": []
  }
}
```

### 9.2 분실물 매칭 후보

| 항목 | 값 |
|------|-----|
| **Method / URL** | `GET /api/v1/lost-items/{id}/matches` |
| **인증** | 없음 |

**응답 `data` (`LostItemMatchesResult`)**

| 필드 | 설명 |
|------|------|
| `status` | 동일 |
| `matches[]` | `FoundItemMatchResponse` — `locationScore` + `foundItem` (`FoundItemSummaryResponse`) |

HTTP 분기·폴링 로직은 습득물과 **동일** (202/200/503).

### 9.3 폴링 시퀀스 (권장)

```mermaid
sequenceDiagram
    participant App as Android App
    participant API as Finders API

    App->>API: POST /found-items (등록)
    API-->>App: 200 + item id

    loop 최대 N회 (예: 30회, 2초 간격)
        App->>API: GET /found-items/{id}/matches
        alt 202 CALCULATING
            API-->>App: 202, matches=[]
        else 200 COMPLETED
            API-->>App: 200, matches=[...]
            Note over App: 폴링 종료, UI 표시
        else 503 FAILED
            API-->>App: 503, status=FAILED
            Note over App: 잠시 후 재시도 또는 안내
        end
    end
```

---

## 10. 정적 리소스

| 항목 | 값 |
|------|-----|
| **URL 패턴** | `GET /uploads/**` |
| **인증** | 없음 |
| **예시** | `http://localhost:8080/uploads/found-items/{uuid}.png` |

등록·수정 API 응답의 `imageUrl`을 그대로 이미지 로딩에 사용하면 됩니다 (Glide/Coil 등).

---

## 11. Android 구현 가이드

### 11.1 Retrofit 공통 설정

```kotlin
// ApiResponse 래퍼
data class ApiResponse<T>(
    val success: Boolean,
    val message: String,
    val data: T?,
    val errors: Map<String, String>?
)

// 403 분기: 응답 body에 "timestamp" 필드 있으면 Spring Security 미인증
```

**Interceptor 예시:**

```kotlin
class AuthInterceptor(private val tokenStore: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val token = tokenStore.accessToken ?: return chain.proceed(chain.request())
        val request = chain.request().newBuilder()
            .addHeader("Authorization", "Bearer $token")
            .build()
        return chain.proceed(request)
    }
}
```

### 11.2 토큰 갱신 플로우

1. API 호출 → 403 + Spring 형식 → `/auth/reissue` 호출
2. 재발급 성공 → 새 토큰 저장 후 **원 요청 재시도**
3. 재발급 실패 → 로그인 화면

### 11.3 multipart 등록 (습득물)

```kotlin
val requestJson = gson.toJson(createRequest)
    .toRequestBody("application/json".toMediaType())

val imagePart = MultipartBody.Part.createFormData(
    "image",
    file.name,
    file.asRequestBody("image/jpeg".toMediaType())
)

api.createFoundItem(
    request = MultipartBody.Part.createFormData("request", null, requestJson),
    image = imagePart
)
```

### 11.4 목록·캐시

- 페이지네이션 **없음** → 초기 로드 시 전체 `SEARCHING` 목록
- 건물별 습득물: `GET /found-items?buildingName={name}`
- `RETURNED` 항목은 목록에 안 나옴 → 상세는 ID로 직접 조회 가능

### 11.5 작성자 권한 UI

- `userId`(상세 응답) vs 로그인 사용자 ID 비교 → 수정/삭제/반환(해결)완료 버튼 노출
- `SEARCHING`·`RETURNED` 모두 작성자는 수정·삭제 가능 (공개 목록에는 `SEARCHING`만 노출)
- 서버도 동일 검증 (403)

### 11.6 OpenAPI 코드 생성 (권장)

```bash
curl -s http://localhost:8080/v3/api-docs -o openapi.json
# OpenAPI Generator로 Kotlin data class / Retrofit interface 생성
```

---

## 12. 데이터 모델 참조

### 12.1 `FoundItemResponse` (상세)

| 필드 | 타입 | Nullable | 조건 |
|------|------|:--------:|------|
| `id` | long | X | |
| `userId` | long | X | |
| `title` | string | X | |
| `kind` | string | X | |
| `content` | string | X | |
| `imageUrl` | string | X | |
| `itemStatus` | string | X | `SEARCHING` \| `RETURNED` |
| `locationType` | string | X | `INDOOR` \| `OUTDOOR` |
| `buildingName` | string | O | INDOOR |
| `floor` | int | O | INDOOR |
| `latitude` | double | O | OUTDOOR |
| `longitude` | double | O | OUTDOOR |
| `associatedBuildingNames` | string[] | X | |
| `createdAt` | string | X | |
| `updatedAt` | string | X | |

### 12.2 `LoginResponse`

| 필드 | 타입 |
|------|------|
| `accessToken` | string |
| `refreshToken` | string |

### 12.3 API별 HTTP 상태 매트릭스

| API | 200 | 202 | 400 | 403 | 404 | 409 | 503 |
|-----|:---:|:---:|:---:|:---:|:---:|:---:|:---:|
| Auth login/reissue/join/email | O | - | O | - | - | - | - |
| Auth logout/withdraw | O | - | - | O | - | - | - |
| GET users/me | O | - | - | O | - | - | - |
| GET found-items (목록) | O | - | O** | - | - | - | - |
| GET found-items/{id} | O | - | - | - | O | - | - |
| POST/PATCH found-items | O | - | O | O | O | - | - |
| GET found-items/{id}/matches | O | O | - | - | O | - | O |
| PATCH found-items/{id}/status | O | - | - | O | O | O | - |
| Found item comments | O | - | O | O | O | - | - |
| Lost items (대칭) | O | - | O | O | O | - | - |
| GET lost-items/{id}/matches | O | O | - | - | O | - | O |
| Lost item comments | O | - | O | O | O | - | - |

\*\* buildingName 잘못된 경우만

---

## 부록: 인증 불필요 경로 (SecurityConfig 기준)

```
POST /api/v1/auth/email/**
POST /api/v1/auth/join
POST /api/v1/auth/login
POST /api/v1/auth/reissue
GET  /api/v1/found-items/**
GET  /api/v1/lost-items/**
GET  /uploads/**
GET  /swagger-ui/** , /v3/api-docs/**
```

그 외 모든 경로는 JWT **필수**.

---

*문서 생성: finders-service 전체 Controller·DTO·SecurityConfig·application.yaml 기준.*  
*상세 예시 JSON은 Swagger UI 또는 `/v3/api-docs`와 동기화되어 있습니다.*
