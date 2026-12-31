# ADMIN API 명세서 — 모집 준비 (담당: 강철웅)

| 기능 | 상태 |
|---|---|
| 1. 모집 공고 관리 | ✅ 사용 가능 |
| 2. 파일 업로드 | ⬜ 예정 |
| 3. 지원서 양식 | ⬜ 예정 |
| 4. 회원 기수 | ⬜ 예정 |

인증, 공통 응답·에러 형식은 공통 명세를 따른다. 아래 응답 예시는 `data` 부분이다. 모집 공고 API는 `ADMIN`, `MASTER`만 쓸 수 있다.

### 날짜와 시간

- 보낼 때: 시간대를 붙인다. 예: `2027-01-02T00:00:00+09:00`
- 받을 때: `data` 안의 일시는 **UTC**로 온다. 예: `2027-01-01T15:00:00Z`
- 공통 응답의 `timestamp`만 **한국 시간**이고 시간대 표시가 없다. 예: `2027-01-02T00:00:00`
- 면접 날짜(`interviewStartDate`, `interviewEndDate`)는 시간 없는 한국 날짜다. 예: `2027-01-23`

---

## 1. 모집 공고 관리 ✅

| 메서드 | URL | 설명 |
|---|---|---|
| GET | `/api/admin/recruitments` | 목록과 상태별 건수 |
| GET | `/api/admin/recruitments/{recruitmentId}` | 상세 |
| POST | `/api/admin/recruitments` | 등록, 임시저장 |
| PUT | `/api/admin/recruitments/{recruitmentId}` | 수정 |
| DELETE | `/api/admin/recruitments/{recruitmentId}` | 삭제 |
| POST | `/api/admin/recruitments/{recruitmentId}/close` | 조기 마감 |
| POST | `/api/admin/recruitments/{recruitmentId}/reopen` | 다시 모집 |

### 값 목록

| 이름 | 값 |
|---|---|
| `part` | `PRODUCT_MANAGER` 기획, `DESIGN` 디자인, `FRONTEND` 프론트엔드, `BACKEND` 백엔드 |
| `recruitmentType` | `REGULAR` 정규 모집, `ADDITIONAL` 추가 모집 |
| `publishStatus` | `DRAFT` 임시저장, `PUBLISHED` 공개 |
| `status` | `DRAFT` 임시저장, `SCHEDULED` 모집 예정, `OPEN` 모집 중, `CLOSED` 모집 마감 |

`status`는 서버가 조회 시점에 일정과 조기 마감 여부로 계산한다.

### 1-1. 목록 조회

`GET /api/admin/recruitments`

| 쿼리 (모두 선택) | 설명 |
|---|---|
| `part` | 지원 파트 |
| `status` | 모집 상태 |
| `generation` | 기수 |
| `keyword` | 제목 부분 검색 (대소문자 구분 없음) |

- 조건은 함께 적용한다. 페이지는 나누지 않는다.
- 정렬은 파트 순, 같은 파트는 등록 순이다.
- `summary`는 검색·필터와 무관한 전체 건수다. 삭제한 공고는 뺀다.

응답 `200`의 `data`

```json
{
  "summary": { "totalCount": 3, "scheduledCount": 0, "openCount": 1, "closedCount": 1, "draftCount": 1 },
  "content": [
    {
      "recruitmentId": "1",
      "generation": 15,
      "part": "BACKEND",
      "recruitmentType": "REGULAR",
      "title": "코테이토 15기 백엔드 파트 모집",
      "publishStatus": "PUBLISHED",
      "status": "OPEN",
      "daysLeft": 12,
      "closedEarly": false,
      "applicationEndAt": "2027-01-16T14:59:00Z",
      "applicantCount": 24,
      "createdAt": "2026-12-28T03:00:00Z",
      "createdByName": "홍길동",
      "updatedAt": "2026-12-29T05:00:00Z",
      "updatedByName": "홍길동"
    }
  ]
}
```

- `daysLeft`: 모집 중일 때만 값이 있다(D-N). 그 밖에는 `null`, 마감 당일은 `0`이다.
- `applicantCount`: 제출한 지원서만 센다.
- `createdByName`, `updatedByName`: 이름이 없는 회원이면 `null`이다.
- 임시저장 공고는 `generation`, `part`, `title`, `applicationEndAt`이 `null`일 수 있다.

**추가 모집 안내창**: `generation`과 `part`를 함께 보내 기존 공고를 확인한다. 결과가 있으면 `ADDITIONAL`을 자동 선택하는 것은 프론트가 한다.

### 1-2. 상세 조회

`GET /api/admin/recruitments/{recruitmentId}`

응답 `200`의 `data`

```json
{
  "recruitmentId": "1",
  "generation": 15,
  "part": "BACKEND",
  "recruitmentType": "REGULAR",
  "title": "코테이토 15기 백엔드 파트 모집",
  "regularSession": "매주 금요일 19시",
  "activityPeriod": "2027년 01월 ~ 2027년 06월",
  "content": "<h2>이런 활동을 합니다</h2>",
  "applicationStartAt": "2027-01-01T15:00:00Z",
  "applicationEndAt": "2027-01-16T14:59:00Z",
  "documentResultAt": "2027-01-20T09:00:00Z",
  "interviewStartDate": "2027-01-23",
  "interviewEndDate": "2027-01-24",
  "finalResultAt": "2027-01-28T09:00:00Z",
  "publishStatus": "PUBLISHED",
  "status": "OPEN",
  "daysLeft": 12,
  "closedEarly": false,
  "applicantCount": 24,
  "version": 0
}
```

- `version`은 수정할 때 다시 보낸다.
- `content`는 서버가 걸러내지 않은 HTML이다. **화면에 그릴 때 스크립트를 제거해야 한다.**

에러: `RECRUITMENT-003`(404) 없는 공고, 삭제한 공고

### 1-3. 등록 · 임시저장

`POST /api/admin/recruitments`

```json
{
  "publishStatus": "PUBLISHED",
  "generation": 15,
  "part": "BACKEND",
  "recruitmentType": "REGULAR",
  "title": "코테이토 15기 백엔드 파트 모집",
  "regularSession": "매주 금요일 19시",
  "activityPeriod": "2027년 01월 ~ 2027년 06월",
  "content": "<h2>이런 활동을 합니다</h2>",
  "applicationStartAt": "2027-01-02T00:00:00+09:00",
  "applicationEndAt": "2027-01-16T23:59:00+09:00",
  "documentResultAt": "2027-01-20T18:00:00+09:00",
  "interviewStartDate": "2027-01-23",
  "interviewEndDate": "2027-01-24",
  "finalResultAt": "2027-01-28T18:00:00+09:00"
}
```

| 필드 | 공개(`PUBLISHED`) | 임시저장(`DRAFT`) | 제한 |
|---|---|---|---|
| `publishStatus` | 필수 | 필수 | |
| `generation` | 필수 | 선택 | 1 이상 |
| `part` | 필수 | 선택 | |
| `recruitmentType` | 선택 | 선택 | 생략하면 `REGULAR` |
| `title` | 필수 | 선택 | 50자 |
| `regularSession` | 필수 | 선택 | 100자 |
| `activityPeriod` | 필수 | 선택 | 100자 |
| `content` | 필수 | 선택 | 100,000자 |
| 일정 6개 | 필수 | 선택 | 아래 순서 |

일정 순서 (공개할 때만 검사)

접수 시작 < 접수 마감 < 서류 발표 < 면접 시작 ≤ 면접 종료 < 최종 발표

- 접수 마감은 현재 이후여야 한다.
- 면접 날짜와 발표 일시는 한국 날짜로 비교한다. 서류 발표와 면접 시작, 면접 종료와 최종 발표는 같은 날이 안 된다.

응답 `201`의 `data`

```json
{ "recruitmentId": "1", "publishStatus": "PUBLISHED" }
```

에러

| 코드 | 상태 | 뜻 |
|---|---|---|
| `COMMON-001` | 400 | 길이·형식 오류, `publishStatus` 없음 |
| `RECRUITMENT-001` | 400 | 공개에 필요한 값 없음 (`message`에 항목 안내) |
| `RECRUITMENT-002` | 400 | 일정 순서 오류 (`message`에 안내) |

**임시 저장 후 나가기**는 `publishStatus: "DRAFT"`로 보내면 된다.

### 1-4. 수정

`PUT /api/admin/recruitments/{recruitmentId}`

요청은 등록과 같고 `version`이 더 필요하다. **전체 값을 보낸다. 보내지 않은 항목은 비워진다.**

- 공개한 공고는 `generation`, `part`, `recruitmentType`을 바꿀 수 없고 `DRAFT`로 되돌릴 수 없다.
- 이미 공개한 공고는 접수 마감을 바꿀 때만 "마감이 현재 이후"를 검사한다.
- 조기 마감한 공고는 수정해도 계속 마감이다.

응답 `200`의 `data`: 상세 조회와 같은 형식 (새 `version` 포함)

에러

| 코드 | 상태 | 뜻 |
|---|---|---|
| `COMMON-001` | 400 | 길이·형식 오류, `version` 없음 |
| `RECRUITMENT-001`, `002` | 400 | 등록과 같음 |
| `RECRUITMENT-003` | 404 | 없는 공고 |
| `RECRUITMENT-004` | 409 | 바꿀 수 없는 항목을 바꿈 |
| `RECRUITMENT-005` | 409 | 다른 운영진이 먼저 수정. 다시 불러온다 |

### 1-5. 삭제

`DELETE /api/admin/recruitments/{recruitmentId}`

- 본문 없음. 응답 `200`, `data` 없음.
- 되돌릴 수 없다. 제출된 지원서는 보관한다.
- 확인 팝업의 지원자 수는 상세의 `applicantCount`를 쓴다.

에러: `RECRUITMENT-003`(404)

### 1-6. 조기 마감

`POST /api/admin/recruitments/{recruitmentId}/close`

- 본문 없음. **모집 중(`OPEN`)인 공고만** 가능하다.
- 응답 `200`의 `data`: 상세 조회와 같은 형식

에러: `RECRUITMENT-003`(404), `RECRUITMENT-004`(409) 모집 중이 아님

### 1-7. 다시 모집

`POST /api/admin/recruitments/{recruitmentId}/reopen`

- 본문 없음. 조기 마감했고 **접수 마감 전**인 공고만 가능하다.
- 마감이 지났으면 수정에서 마감 일시를 먼저 바꾼다.
- 응답 `200`의 `data`: 상세 조회와 같은 형식

에러: `RECRUITMENT-003`(404), `RECRUITMENT-004`(409)

---

## 2. 파일 업로드 ⬜ 예정

아직 만들지 않았다. 경로와 요청·응답은 바뀔 수 있다.

| 메서드 | URL | 설명 |
|---|---|---|
| POST | `/api/admin/files` | 이미지 업로드. 파일 ID와 URL 반환 |
| GET | `/api/files/{fileId}` | 공개 이미지 보기 (로그인 불필요) |

- 형식은 JPG, PNG, 크기는 5MB 이하.
- 모집 상세 본문, 배너, 발표 이미지에 쓴다.

## 3. 지원서 양식 ⬜ 예정

아직 만들지 않았다. 양식 JSON 구조는 합의 전이다.

| 메서드 | URL | 설명 |
|---|---|---|
| GET | `/api/admin/application-forms/{part}` | 파트의 최신 양식 |
| PUT | `/api/admin/application-forms/{part}` | 5단계 전체 저장 (새 버전) |

## 4. 회원 기수 ⬜ 예정

`GET /api/admin/members`에 기수 필터와 기수별 건수를 추가할 예정이다. 파라미터 이름은 정하지 않았다.
