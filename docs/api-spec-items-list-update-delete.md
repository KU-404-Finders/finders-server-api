# 404 Finders API 명세서 — 습득물·분실물 (목록 / 수정 / 삭제)

> **대상 API (6개)**  
> 1. 습득물 목록 조회 (전체)  
> 2. 습득물 목록 조회 (건물별)  
> 3. 습득물 수정  
> 4. 습득물 삭제  
> 5. 분실물 수정  
> 6. 분실물 삭제  

> **문서 버전:** 코드 기준 v1 (`/api/v1`)  
> **Base URL 예시:** `http://localhost:8080/api/v1`  
> **Swagger UI:** `{host}/swagger-ui.html` (springdoc)

---

# 0. 공통 사항

## 0.1 HTTP 헤더

| API 그룹 | Authorization | Content-Type |
|----------|---------------|--------------|
| 습득물 목록 조회 | **불필요** | (요청 본문 없음) |
| 습득물·분실물 수정 | `Bearer {accessToken}` **필수** | `multipart/form-data` |
| 습득물·분실물 삭제 | `Bearer {accessToken}` **필수** | (요청 본문 없음) |

```
Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...
```

- 로그인 API에서 발급받은 **Access Token** 사용
- 토큰 없음·만료·위조 시 Spring Security **403** (본문 형식이 `ApiResponse`와 다름 → [0.4](#04-인증-실패-403-spring-security-기본) 참고)

## 0.2 공통 응답 래퍼 `ApiResponse<T>`

모든 비즈니스 성공/실패(4xx, 대부분의 200)는 아래 JSON 구조를 따릅니다.

| 필드 | 타입 | 설명 |
|------|------|------|
| `success` | boolean | `true` = 성공, `false` = 실패 |
| `message` | string | 사용자/클라이언트용 설명 메시지 (API마다 고정 문구) |
| `data` | T \| null | 성공 시 페이로드. 없으면 `null` |
| `errors` | object \| null | Bean Validation 등 필드 오류. 키=필드명, 값=메시지 |

성공 시 `errors`는 보통 JSON에 **포함되지 않음** (`@JsonInclude(NON_NULL)`).

### 성공 응답 골격

```json
{
  "success": true,
  "message": "API별 성공 메시지",
  "data": {}
}
```

### 실패 응답 골격 (단일 메시지)

```json
{
  "success": false,
  "message": "오류 설명",
  "data": null,
  "errors": null
}
```

### 실패 응답 골격 (필드 검증)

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

## 0.3 열거형 (Enum)

### `itemStatus` (습득물·분실물 공통)

| 값 | 의미 | 목록 API 노출 |
|----|------|---------------|
| `SEARCHING` | 찾는 중 / 미반환 | **O** (목록에만 포함) |
| `RETURNED` | 반환·해결 완료 | **X** (목록에서 제외) |

### `locationType` (습득물만, 목록·상세)

| 값 | 의미 |
|----|------|
| `INDOOR` | 건물 내부 습득 (`buildingName`, `floor` 사용) |
| `OUTDOOR` | 실외 습득 (`latitude`, `longitude` 사용) |

## 0.4 인증 실패 403 (Spring Security 기본)

수정·삭제 API에서 JWT가 없거나 유효하지 않을 때:

- **HTTP Status:** `403 Forbidden`
- **본문:** Spring 기본 JSON (`ApiResponse` 아님)

```json
{
  "timestamp": "2026-05-22T10:00:00.000+00:00",
  "status": 403,
  "error": "Forbidden",
  "path": "/api/v1/found-items/1"
}
```

작성자 불일치 등 **애플리케이션 403**은 `ApiResponse` 형식입니다 ([각 API 403 예시](#) 참고).

## 0.5 multipart/form-data 공통 (수정 API)

| Part 이름 | 타입 | 필수 | 설명 |
|-----------|------|------|------|
| `request` | `application/json` | **O** | 수정 DTO JSON 문자열 |
| `image` | binary (파일) | X | 새 이미지. 생략 시 기존 URL 유지 |

**프론트엔드 (FormData) 예시**

```javascript
const form = new FormData();
form.append(
  "request",
  new Blob([JSON.stringify(requestBody)], { type: "application/json" })
);
if (file) form.append("image", file);

await fetch(`/api/v1/found-items/${id}`, {
  method: "PATCH",
  headers: { Authorization: `Bearer ${accessToken}` },
  body: form,
});
```

**이미지 제약 (수정 시 `image` part 전송할 때만 검사)**

- 허용 MIME: `image/jpeg`, `image/png`, `image/webp`
- 최대 크기: **10MB**

---

# 1. 습득물 목록 조회

하나의 엔드포인트에서 Query Parameter 유무로 **전체** / **건물별** 조회를 구분합니다.

## 1.1 기본 정보

| 항목 | 값 |
|------|-----|
| **API 이름** | 습득물 목록 조회 |
| **Method** | `GET` |
| **URL** | `/api/v1/found-items` |
| **인증** | 없음 |
| **정렬** | `createdAt` **내림차순** (최신 등록이 배열 앞) |
| **필터** | `itemStatus = SEARCHING` 만 |

## 1.2 동작 설명

### 전체 조회 (`buildingName` 미전송)

- 캠퍼스 전체에서 `SEARCHING` 상태인 모든 습득물 반환
- 성공 메시지: `"습득물 목록 조회 성공"`

### 건물별 조회 (`buildingName` 전송)

- 등록 시 서버가 계산해 둔 **귀속 건물**(`found_item_buildings`) 기준으로 필터
- 귀속 규칙 (등록/수정 시와 동일):
  - **INDOOR:** 습득 건물 1개
  - **OUTDOOR:** 건물 폴리곤 경계까지 **50m 이내** 건물 전부. 없으면 **가장 가까운 건물 1개**
- `buildingName`은 캠퍼스에 **등록된 건물명**이어야 함 (미등록 시 400)
- 성공 메시지: `"건물별 습득물 목록 조회 성공"`

## 1.3 Request

### Query Parameters

| 이름 | 타입 | 필수 | 설명 | 예시 |
|------|------|------|------|------|
| `buildingName` | string | X | 건물명. 생략·빈 문자열이면 전체 조회 | `행정관` |

### Request Headers

```
GET /api/v1/found-items HTTP/1.1
Host: localhost:8080
Accept: application/json
```

### 건물별 Request 예시

```
GET /api/v1/found-items?buildingName=%ED%96%89%EC%A0%95%EA%B4%80 HTTP/1.1
Host: localhost:8080
Accept: application/json
```

**Request Body:** 없음

## 1.4 Response

### 1.4.1 성공 — 전체 목록 (200)

**조건:** `buildingName` 없음, 데이터 1건 이상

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

### 1.4.2 성공 — 전체 목록 빈 배열 (200)

```json
{
  "success": true,
  "message": "습득물 목록 조회 성공",
  "data": []
}
```

### 1.4.3 성공 — 건물별 목록 (200)

**조건:** `buildingName=행정관` 등 유효한 건물명, 데이터 1건 이상

```json
{
  "success": true,
  "message": "건물별 습득물 목록 조회 성공",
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

### 1.4.4 성공 — 건물별 목록 빈 배열 (200)

```json
{
  "success": true,
  "message": "건물별 습득물 목록 조회 성공",
  "data": []
}
```

### 1.4.5 실패 — 미등록 건물명 (400)

**조건:** `buildingName` 지정했으나 캠퍼스 DB에 없는 이름

```json
{
  "success": false,
  "message": "등록되지 않은 건물명입니다: 없는건물",
  "data": null,
  "errors": null
}
```

## 1.5 Response `data[]` 요소 스키마 (`FoundItemSummaryResponse`)

| 필드 | 타입 | Nullable | 설명 |
|------|------|----------|------|
| `id` | number (long) | X | 습득물 PK |
| `title` | string | X | 제목 |
| `kind` | string | X | 분류 (지갑, 우산 등) |
| `imageUrl` | string | X | 업로드된 이미지 절대/상대 URL |
| `itemStatus` | string | X | 항상 `SEARCHING` (목록 API 기준) |
| `locationType` | string | X | `INDOOR` \| `OUTDOOR` |
| `associatedBuildingNames` | string[] | X | 지도 건물 필터용 귀속 건물명 배열 (빈 배열 가능) |
| `createdAt` | string | X | ISO-8601 로컬 datetime (예: `2026-05-16T22:33:09.815988`) |

## 1.6 HTTP 상태 코드 정리

| Status | success | 설명 |
|--------|---------|------|
| 200 | true | 조회 성공 (0건 포함) |
| 400 | false | `buildingName`이 등록되지 않은 건물 |

## 1.7 cURL

```bash
# 전체
curl -s "http://localhost:8080/api/v1/found-items"

# 건물별
curl -s "http://localhost:8080/api/v1/found-items?buildingName=행정관"
```

---

# 2. 습득물 수정

## 2.1 기본 정보

| 항목 | 값 |
|------|-----|
| **API 이름** | 습득물 수정 |
| **Method** | `PATCH` |
| **URL** | `/api/v1/found-items/{id}` |
| **Content-Type** | `multipart/form-data` |
| **인증** | JWT Bearer **필수** |

## 2.2 비즈니스 규칙

| 규칙 | 내용 |
|------|------|
| 작성자 | JWT의 사용자 이메일 = 습득물 등록자만 가능 |
| 상태 | `itemStatus`가 `SEARCHING`일 때만 수정 가능 |
| 이미지 | `image` part **미전송** → 기존 `imageUrl` 유지 |
| 이미지 교체 | `image` 전송 시 새 파일 업로드 후 **기존 스토리지 파일 삭제** |
| 위치 변경 | `location` 전체 교체. `associatedBuildings` **삭제 후 재계산** |
| 매칭 | 수정 완료 후 `FoundItemRegisteredEvent` 발행 → **매칭 job 재계산** 트리거 |

## 2.3 Request

### Path Parameters

| 이름 | 타입 | 필수 | 설명 |
|------|------|------|------|
| `id` | number (long) | O | 수정할 습득물 ID |

### Form Parts

| Part | Content-Type | 필수 | 설명 |
|------|--------------|------|------|
| `request` | `application/json` | O | `FoundItemUpdateRequest` |
| `image` | image/jpeg, png, webp | X | 최대 10MB |

### `FoundItemUpdateRequest` 스키마

| 필드 | 타입 | 필수 | 검증 |
|------|------|------|------|
| `title` | string | O | 2~100자, 공백만 불가 |
| `kind` | string | O | 1~50자 |
| `content` | string | O | 5~2000자 |
| `location` | object | O | `FoundItemLocationRequest` |

### `location` (`FoundItemLocationRequest`) 스키마

| 필드 | 타입 | INDOOR | OUTDOOR |
|------|------|--------|---------|
| `type` | string | `INDOOR` | `OUTDOOR` |
| `buildingName` | string | **필수**, 등록된 건물명 | **금지** (내면 검증 오류) |
| `floor` | integer | **필수**, 0 불가, -1=지하1층 | **금지** |
| `latitude` | number | **금지** | **필수**, -90~90 |
| `longitude` | number | **금지** | **필수**, -180~180 |

추가 서버 검증: 실내·실외 좌표는 **건국대 서울캠퍼스 경계 내**여야 함.

### Request JSON 예시 — INDOOR (`request` part)

```json
{
  "title": "검은 지갑 습득 (수정)",
  "kind": "지갑",
  "content": "행정관 2층에서 검은색 지갑을 주웠습니다.",
  "location": {
    "type": "INDOOR",
    "buildingName": "행정관",
    "floor": 2
  }
}
```

### Request JSON 예시 — OUTDOOR (`request` part)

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

### HTTP Raw 요청 예시

```http
PATCH /api/v1/found-items/1 HTTP/1.1
Host: localhost:8080
Authorization: Bearer {accessToken}
Content-Type: multipart/form-data; boundary=----boundary

------boundary
Content-Disposition: form-data; name="request"; filename="request.json"
Content-Type: application/json

{"title":"검은 지갑 습득 (수정)","kind":"지갑","content":"행정관 2층에서 검은색 지갑을 주웠습니다.","location":{"type":"INDOOR","buildingName":"행정관","floor":2}}
------boundary
Content-Disposition: form-data; name="image"; filename="photo.jpg"
Content-Type: image/jpeg

{binary}
------boundary--
```

## 2.4 Response

### 2.4.1 성공 (200)

```json
{
  "success": true,
  "message": "습득물이 수정되었습니다.",
  "data": {
    "id": 1,
    "userId": 4,
    "title": "검은 지갑 습득 (수정)",
    "kind": "지갑",
    "content": "행정관 2층에서 검은색 지갑을 주웠습니다.",
    "imageUrl": "http://localhost:8080/uploads/found-items/updated.png",
    "itemStatus": "SEARCHING",
    "locationType": "INDOOR",
    "buildingName": "행정관",
    "floor": 2,
    "latitude": null,
    "longitude": null,
    "associatedBuildingNames": ["행정관"],
    "createdAt": "2026-05-14T23:27:58.229208",
    "updatedAt": "2026-05-17T10:00:00"
  }
}
```

### 2.4.2 실패 — 이미지 용량 (400)

```json
{
  "success": false,
  "message": "이미지 크기는 10MB 이하여야 합니다.",
  "data": null,
  "errors": null
}
```

### 2.4.3 실패 — 이미지 형식 (400)

```json
{
  "success": false,
  "message": "이미지는 JPEG, PNG, WEBP 형식만 업로드할 수 있습니다.",
  "data": null,
  "errors": null
}
```

### 2.4.4 실패 — Bean Validation (400)

```json
{
  "success": false,
  "message": "입력 값을 확인해 주세요.",
  "data": null,
  "errors": {
    "title": "제목은 2자 이상 100자 이하여야 합니다."
  }
}
```

**location 관련 검증 메시지 예시 (errors 키는 필드 경로)**

```json
{
  "success": false,
  "message": "입력 값을 확인해 주세요.",
  "data": null,
  "errors": {
    "location.buildingName": "건물명은 필수입니다.",
    "location.floor": "층수는 0일 수 없습니다.",
    "location.latitude": "실내 위치에는 위·경도를 포함할 수 없습니다.",
    "location.buildingName": "실외 위치에는 건물명·층수를 포함할 수 없습니다."
  }
}
```

### 2.4.5 실패 — 캠퍼스 경계 (400)

```json
{
  "success": false,
  "message": "위치는 건국대학교 서울캠퍼스 경계 안에 있어야 합니다.",
  "data": null,
  "errors": null
}
```

### 2.4.6 실패 — 미등록 건물 (400)

```json
{
  "success": false,
  "message": "등록되지 않은 건물명입니다: 없는건물",
  "data": null,
  "errors": null
}
```

### 2.4.7 실패 — 작성자 아님 (403, ApiResponse)

```json
{
  "success": false,
  "message": "작성자만 습득물을 수정하거나 삭제할 수 있습니다.",
  "data": null,
  "errors": null
}
```

### 2.4.8 실패 — 리소스 없음 (404)

```json
{
  "success": false,
  "message": "존재하지 않는 습득물입니다.",
  "data": null,
  "errors": null
}
```

### 2.4.9 실패 — 이미 반환 완료 (409)

```json
{
  "success": false,
  "message": "이미 반환 완료된 습득물은 수정·삭제할 수 없습니다.",
  "data": null,
  "errors": null
}
```

## 2.5 Response `data` 스키마 (`FoundItemResponse`)

| 필드 | 타입 | Nullable | 설명 |
|------|------|----------|------|
| `id` | number | X | 습득물 ID |
| `userId` | number | X | 작성자 사용자 ID |
| `title` | string | X | 제목 |
| `kind` | string | X | 분류 |
| `content` | string | X | 상세 내용 |
| `imageUrl` | string | X | 이미지 URL |
| `itemStatus` | string | X | 수정 성공 시 `SEARCHING` |
| `locationType` | string | X | `INDOOR` \| `OUTDOOR` |
| `buildingName` | string | O | INDOOR일 때만 |
| `floor` | integer | O | INDOOR일 때만 |
| `latitude` | number | O | OUTDOOR일 때만 |
| `longitude` | number | O | OUTDOOR일 때만 |
| `associatedBuildingNames` | string[] | X | 재계산된 귀속 건물 |
| `createdAt` | string | X | 최초 등록 시각 |
| `updatedAt` | string | X | 마지막 수정 시각 |

## 2.6 HTTP 상태 코드 정리

| Status | 설명 |
|--------|------|
| 200 | 수정 성공 |
| 400 | 검증·이미지·위치 오류 |
| 403 | JWT 없음(Spring) 또는 작성자 아님(ApiResponse) |
| 404 | ID 없음 |
| 409 | `RETURNED` 상태 |

## 2.7 cURL

```bash
curl -s -X PATCH "http://localhost:8080/api/v1/found-items/1" \
  -H "Authorization: Bearer {accessToken}" \
  -F 'request={"title":"검은 지갑 습득 (수정)","kind":"지갑","content":"행정관 2층","location":{"type":"INDOOR","buildingName":"행정관","floor":2}};type=application/json' \
  -F "image=@./photo.jpg"
```

---

# 3. 습득물 삭제

## 3.1 기본 정보

| 항목 | 값 |
|------|-----|
| **API 이름** | 습득물 삭제 |
| **Method** | `DELETE` |
| **URL** | `/api/v1/found-items/{id}` |
| **인증** | JWT Bearer **필수** |
| **Request Body** | 없음 |

## 3.2 비즈니스 규칙

| 규칙 | 내용 |
|------|------|
| 작성자 | 등록자만 삭제 가능 |
| 상태 | `SEARCHING`만 삭제 가능 |
| 연쇄 삭제 | ① 스토리지 이미지 파일 ② 해당 습득물 **댓글 전체** ③ **매칭 job(Redis 등)** ④ 습득물 엔티티 |

## 3.3 Request

### Path Parameters

| 이름 | 타입 | 필수 | 설명 |
|------|------|------|------|
| `id` | number | O | 삭제할 습득물 ID |

### Request 예시

```http
DELETE /api/v1/found-items/1 HTTP/1.1
Host: localhost:8080
Authorization: Bearer {accessToken}
```

## 3.4 Response

### 3.4.1 성공 (200)

```json
{
  "success": true,
  "message": "습득물이 삭제되었습니다.",
  "data": null
}
```

### 3.4.2 실패 — 작성자 아님 (403)

```json
{
  "success": false,
  "message": "작성자만 습득물을 수정하거나 삭제할 수 있습니다.",
  "data": null,
  "errors": null
}
```

### 3.4.3 실패 — 없음 (404)

```json
{
  "success": false,
  "message": "존재하지 않는 습득물입니다.",
  "data": null,
  "errors": null
}
```

### 3.4.4 실패 — 반환 완료 (409)

```json
{
  "success": false,
  "message": "이미 반환 완료된 습득물은 수정·삭제할 수 없습니다.",
  "data": null,
  "errors": null
}
```

## 3.5 HTTP 상태 코드 정리

| Status | 설명 |
|--------|------|
| 200 | 삭제 성공 |
| 403 | 인증/작성자 |
| 404 | 없음 |
| 409 | `RETURNED` |

## 3.6 cURL

```bash
curl -s -X DELETE "http://localhost:8080/api/v1/found-items/1" \
  -H "Authorization: Bearer {accessToken}"
```

---

# 4. 분실물 수정

## 4.1 기본 정보

| 항목 | 값 |
|------|-----|
| **API 이름** | 분실물 수정 |
| **Method** | `PATCH` |
| **URL** | `/api/v1/lost-items/{id}` |
| **Content-Type** | `multipart/form-data` |
| **인증** | JWT Bearer **필수** |

## 4.2 비즈니스 규칙

| 규칙 | 내용 |
|------|------|
| 작성자 | 등록자만 수정 |
| 상태 | `SEARCHING`만 |
| 위치 | `indoorSpots`·`outdoorPoints` **전체 교체** (기존 spot/point 삭제 후 재등록) |
| 위치 개수 | 실내 최대 **3**, 실외 최대 **10**, **둘 중 하나 이상 1개 필수** |
| 이미지 | 습득물 수정과 동일 (선택, 교체 시 기존 파일 삭제) |
| 매칭 | `LostItemRegisteredEvent` → 매칭 job 재계산 |

## 4.3 Request

### Path Parameters

| 이름 | 타입 | 필수 | 설명 |
|------|------|------|------|
| `id` | number | O | 분실물 ID |

### Form Parts

| Part | 필수 | 설명 |
|------|------|------|
| `request` | O | `LostItemUpdateRequest` JSON |
| `image` | X | JPEG/PNG/WEBP, 최대 10MB |

### `LostItemUpdateRequest` 스키마

| 필드 | 타입 | 필수 | 검증 |
|------|------|------|------|
| `title` | string | O | 2~100자 |
| `kind` | string | O | 1~50자 |
| `content` | string | O | 5~2000자 |
| `indoorSpots` | array | △ | 최대 3. `outdoorPoints`와 합쳐 **최소 1개 위치** 필요 |
| `outdoorPoints` | array | △ | 최대 10 |

### `indoorSpots[]` 요소

| 필드 | 타입 | 필수 | 설명 |
|------|------|------|------|
| `buildingName` | string | O | 등록된 캠퍼스 건물명 |
| `floor` | integer | O | 0 불가, -1=지하1층 |

### `outdoorPoints[]` 요소

| 필드 | 타입 | 필수 | 설명 |
|------|------|------|------|
| `latitude` | number | O | -90 ~ 90, 캠퍼스 내 |
| `longitude` | number | O | -180 ~ 180, 캠퍼스 내 |

응답의 `sortOrder`는 서버가 배열 인덱스(0부터)로 부여합니다. 요청 JSON에는 **포함하지 않음**.

### Request JSON 예시 — 실내만

```json
{
  "title": "검은 지갑 분실 (수정)",
  "kind": "지갑",
  "content": "행정관 1층 근처에서 분실했습니다.",
  "indoorSpots": [
    {
      "buildingName": "행정관",
      "floor": 1
    }
  ],
  "outdoorPoints": []
}
```

### Request JSON 예시 — 실외만

```json
{
  "title": "캠퍼스 길 분실",
  "kind": "가방",
  "content": "행정관·언어교육원 사이 길에서 분실한 것 같습니다.",
  "indoorSpots": [],
  "outdoorPoints": [
    {
      "latitude": 37.5429,
      "longitude": 127.0751
    }
  ]
}
```

### Request JSON 예시 — 실내 + 실외 혼합

```json
{
  "title": "에어팟 분실 (수정)",
  "kind": "이어폰",
  "content": "경영관과 야외 이동 경로에서 분실했습니다.",
  "indoorSpots": [
    {
      "buildingName": "경영관",
      "floor": 3
    }
  ],
  "outdoorPoints": [
    {
      "latitude": 37.5441,
      "longitude": 127.0759
    }
  ]
}
```

### Request JSON 예시 — 실내 복수 (최대 3)

```json
{
  "title": "노트북 분실",
  "kind": "전자기기",
  "content": "경영관과 공학관을 오가며 분실한 것 같습니다.",
  "indoorSpots": [
    { "buildingName": "경영관", "floor": 2 },
    { "buildingName": "공학관", "floor": 1 }
  ],
  "outdoorPoints": []
}
```

## 4.4 Response

### 4.4.1 성공 (200)

```json
{
  "success": true,
  "message": "분실물이 수정되었습니다.",
  "data": {
    "id": 1,
    "userId": 2,
    "title": "에어팟 분실 (수정)",
    "kind": "이어폰",
    "content": "어제 오후 경영관 4층에서 분실한 것 같습니다.",
    "imageUrl": "http://localhost:8080/uploads/lost-items/updated.png",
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
    "updatedAt": "2026-05-17T10:00:00"
  }
}
```

### 4.4.2 실패 — 이미지 용량 (400)

```json
{
  "success": false,
  "message": "이미지 크기는 10MB 이하여야 합니다.",
  "data": null,
  "errors": null
}
```

### 4.4.3 실패 — 이미지 형식 (400)

```json
{
  "success": false,
  "message": "이미지는 JPEG, PNG, WEBP 형식만 업로드할 수 있습니다.",
  "data": null,
  "errors": null
}
```

### 4.4.4 실패 — 필드 검증 (400)

```json
{
  "success": false,
  "message": "입력 값을 확인해 주세요.",
  "data": null,
  "errors": {
    "title": "제목은 2자 이상 100자 이하여야 합니다."
  }
}
```

### 4.4.5 실패 — 위치 미입력 (400)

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

### 4.4.6 실패 — 캠퍼스 경계 (400)

```json
{
  "success": false,
  "message": "위치는 건국대학교 서울캠퍼스 경계 안에 있어야 합니다.",
  "data": null,
  "errors": null
}
```

### 4.4.7 실패 — 미등록 건물 (400)

```json
{
  "success": false,
  "message": "등록되지 않은 건물명입니다: 없는건물",
  "data": null,
  "errors": null
}
```

### 4.4.8 실패 — 작성자 아님 (403)

```json
{
  "success": false,
  "message": "작성자만 분실물을 수정하거나 삭제할 수 있습니다.",
  "data": null,
  "errors": null
}
```

### 4.4.9 실패 — 없음 (404)

```json
{
  "success": false,
  "message": "존재하지 않는 분실물입니다.",
  "data": null,
  "errors": null
}
```

### 4.4.10 실패 — 해결 완료 (409)

```json
{
  "success": false,
  "message": "이미 해결 완료된 분실물은 수정·삭제할 수 없습니다.",
  "data": null,
  "errors": null
}
```

## 4.5 Response `data` 스키마 (`LostItemResponse`)

| 필드 | 타입 | Nullable | 설명 |
|------|------|----------|------|
| `id` | number | X | 분실물 ID |
| `userId` | number | X | 작성자 ID |
| `title` | string | X | 제목 |
| `kind` | string | X | 분류 |
| `content` | string | X | 상세 |
| `imageUrl` | string | O | 없으면 `null` |
| `itemStatus` | string | X | `SEARCHING` |
| `indoorSpots` | array | X | `LostItemIndoorResponse[]`, 빈 배열 가능 |
| `outdoorPoints` | array | X | `LostItemOutdoorResponse[]`, 빈 배열 가능 |
| `createdAt` | string | X | 등록 시각 |
| `updatedAt` | string | X | 수정 시각 |

### `indoorSpots[]` 응답 요소

| 필드 | 타입 | 설명 |
|------|------|------|
| `buildingName` | string | 건물명 |
| `floor` | integer | 층 |
| `sortOrder` | integer | 0부터 순서 |

### `outdoorPoints[]` 응답 요소

| 필드 | 타입 | 설명 |
|------|------|------|
| `latitude` | number | 위도 |
| `longitude` | number | 경도 |
| `sortOrder` | integer | 경로 순서 |

## 4.6 HTTP 상태 코드 정리

| Status | 설명 |
|--------|------|
| 200 | 성공 |
| 400 | 검증·이미지·위치 |
| 403 | 인증/작성자 |
| 404 | 없음 |
| 409 | `RETURNED` |

## 4.7 cURL

```bash
curl -s -X PATCH "http://localhost:8080/api/v1/lost-items/1" \
  -H "Authorization: Bearer {accessToken}" \
  -F 'request={"title":"에어팟 분실 (수정)","kind":"이어폰","content":"경영관 4층","indoorSpots":[{"buildingName":"경영관","floor":4}],"outdoorPoints":[]};type=application/json'
```

---

# 5. 분실물 삭제

## 5.1 기본 정보

| 항목 | 값 |
|------|-----|
| **API 이름** | 분실물 삭제 |
| **Method** | `DELETE` |
| **URL** | `/api/v1/lost-items/{id}` |
| **인증** | JWT Bearer **필수** |
| **Request Body** | 없음 |

## 5.2 비즈니스 규칙

| 규칙 | 내용 |
|------|------|
| 작성자 | 등록자만 |
| 상태 | `SEARCHING`만 |
| 연쇄 삭제 | ① 이미지 파일 ② **댓글 전체** ③ **매칭 job** ④ 분실물 엔티티 (indoor/outdoor 포함) |

## 5.3 Request

```http
DELETE /api/v1/lost-items/1 HTTP/1.1
Host: localhost:8080
Authorization: Bearer {accessToken}
```

## 5.4 Response

### 5.4.1 성공 (200)

```json
{
  "success": true,
  "message": "분실물이 삭제되었습니다.",
  "data": null
}
```

### 5.4.2 실패 — 작성자 아님 (403)

```json
{
  "success": false,
  "message": "작성자만 분실물을 수정하거나 삭제할 수 있습니다.",
  "data": null,
  "errors": null
}
```

### 5.4.3 실패 — 없음 (404)

```json
{
  "success": false,
  "message": "존재하지 않는 분실물입니다.",
  "data": null,
  "errors": null
}
```

### 5.4.4 실패 — 해결 완료 (409)

```json
{
  "success": false,
  "message": "이미 해결 완료된 분실물은 수정·삭제할 수 없습니다.",
  "data": null,
  "errors": null
}
```

## 5.5 cURL

```bash
curl -s -X DELETE "http://localhost:8080/api/v1/lost-items/1" \
  -H "Authorization: Bearer {accessToken}"
```

---

# 6. API별 HTTP 상태 코드 매트릭스

| API | 200 | 400 | 403 | 404 | 409 |
|-----|:---:|:---:|:---:|:---:|:---:|
| GET 습득물 목록 (전체) | O | - | - | - | - |
| GET 습득물 목록 (건물별) | O | O | - | - | - |
| PATCH 습득물 수정 | O | O | O | O | O |
| DELETE 습득물 삭제 | O | - | O | O | O |
| PATCH 분실물 수정 | O | O | O | O | O |
| DELETE 분실물 삭제 | O | - | O | O | O |

---

# 7. 노션 정리용 API 카드 (복사 템플릿)

아래 블록을 API마다 노션 페이지 하나씩으로 나눠 붙여넣으면 됩니다.

---

## [카드] 습득물 목록 — 전체

- **URL:** `GET /api/v1/found-items`
- **Auth:** 없음
- **Request:** 없음
- **Response 200:**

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

---

## [카드] 습득물 목록 — 건물별

- **URL:** `GET /api/v1/found-items?buildingName={건물명}`
- **Auth:** 없음
- **Response 200 message:** `건물별 습득물 목록 조회 성공`
- **Response 400:**

```json
{
  "success": false,
  "message": "등록되지 않은 건물명입니다: 없는건물",
  "data": null,
  "errors": null
}
```

---

## [카드] 습득물 수정

- **URL:** `PATCH /api/v1/found-items/{id}`
- **Auth:** Bearer JWT
- **Body:** `multipart/form-data` → `request` (JSON) + `image` (optional)
- **Request `request` (INDOOR):**

```json
{
  "title": "검은 지갑 습득 (수정)",
  "kind": "지갑",
  "content": "행정관 2층에서 검은색 지갑을 주웠습니다.",
  "location": {
    "type": "INDOOR",
    "buildingName": "행정관",
    "floor": 2
  }
}
```

- **Response 200:** → [2.4.1](#241-성공-200) 참고

---

## [카드] 습득물 삭제

- **URL:** `DELETE /api/v1/found-items/{id}`
- **Auth:** Bearer JWT
- **Response 200:**

```json
{
  "success": true,
  "message": "습득물이 삭제되었습니다.",
  "data": null
}
```

---

## [카드] 분실물 수정

- **URL:** `PATCH /api/v1/lost-items/{id}`
- **Auth:** Bearer JWT
- **Body:** `multipart/form-data`
- **Request `request`:**

```json
{
  "title": "에어팟 분실 (수정)",
  "kind": "이어폰",
  "content": "경영관 4층에서 분실",
  "indoorSpots": [{ "buildingName": "경영관", "floor": 4 }],
  "outdoorPoints": []
}
```

- **Response 200:** → [4.4.1](#441-성공-200) 참고

---

## [카드] 분실물 삭제

- **URL:** `DELETE /api/v1/lost-items/{id}`
- **Auth:** Bearer JWT
- **Response 200:**

```json
{
  "success": true,
  "message": "분실물이 삭제되었습니다.",
  "data": null
}
```

---

*최종 갱신: `FoundItemController`, `LostItemController`, DTO·Validator·Service 기준.*
