# 모집 공고 등록·임시저장 API (이슈 #60 · PR #61)

| 항목 | 내용 |
|---|---|
| 작성 | 2026-12-28 |
| 브랜치 | `feat/60-recruitment-create` → `develop` |
| 커밋 | `90fb4a9` (기능), `3eb062c` (테스트), `604b5fb` (리뷰 반영), `721a786` (리뷰 반영 테스트) |
| 명세 | 5.2.1.3 공고 등록 |
| 변경 | `POST /api/admin/recruitments`, 에러 코드 `RECRUITMENT-001`·`002` |

## 배경

공고 목록·수정, 지원서 작성은 모두 공고 데이터가 있어야 동작한다. 모집 공고 기능 중 가장 먼저 만들었다.
테이블과 엔터티는 [56-domain-entities.md](56-domain-entities.md) 에서 만든 것을 그대로 쓴다. 마이그레이션은 추가하지 않았다.

## 구현 내용

### 요청이 지나가는 순서

```text
AdminRecruitmentController   요청 받기, 길이·범위 검사(@Valid), 일시를 UTC 로 변환
        │ RecruitmentDetails
RecruitmentService           운영진 권한 확인, 저장
        │
Recruitment.create           공개 등록이면 필수값·일정 순서 검사 후 생성
```

| 클래스 | 역할 |
|---|---|
| `api/admin/recruitment/controller/AdminRecruitmentController` | 엔드포인트와 Swagger 설명 |
| `api/admin/recruitment/dto/CreateRecruitmentRequest` | 입력값, 항상 지켜야 하는 제한 |
| `api/admin/recruitment/dto/CreateRecruitmentResponse` | 저장한 공고의 ID 와 게시 설정 |
| `domain/recruitment/entity/RecruitmentDetails` | 입력값 묶음과 공개 조건 검사 |
| `domain/recruitment/entity/Recruitment` | `create` 정적 팩토리 추가 |
| `domain/recruitment/service/RecruitmentService` | 권한 확인과 저장 |
| `domain/recruitment/repository/RecruitmentRepository` | 저장소 |

함께 고친 설정:

| 파일 | 내용 |
|---|---|
| `SecurityConfig` | `POST /api/admin/recruitments` 는 로그인 필요 |
| `CorsConfig` | 로컬 HTTPS 프론트에서 이 경로의 `POST` 허용 |
| `SwaggerConfig` | `관리자 · 모집 공고` 문서 그룹 |
| `AuthOpenApi` | JWT 모드에서 이 API 의 Bearer 인증 표시 |

## API 명세

### `POST /api/admin/recruitments`

권한: 이용 중(ACTIVE)인 ADMIN·MASTER. CSRF 토큰(`X-CSRF-TOKEN`)이 필요하다.

| 필드 | 형식 | 항상 검사 | 공개 등록일 때 |
|---|---|---|---|
| `publishStatus` | `PUBLISHED`, `DRAFT` | 필수 | |
| `generation` | 정수 | 1 이상 | 필수 |
| `part` | `PRODUCT_MANAGER`, `DESIGN`, `FRONTEND`, `BACKEND` | | 필수 |
| `recruitmentType` | `REGULAR`, `ADDITIONAL` | 생략하면 `REGULAR` | |
| `title` | 문자열 | 50자 이하 | 필수 |
| `regularSession` | 문자열 | 100자 이하 | 필수 |
| `activityPeriod` | 문자열 | 100자 이하 | 필수 |
| `content` | HTML 문자열 | 100,000자 이하 | 필수 |
| `applicationStartAt` | 시간대 포함 일시 | | 필수 |
| `applicationEndAt` | 시간대 포함 일시 | | 필수 |
| `documentResultAt` | 시간대 포함 일시 | | 필수 |
| `interviewStartDate` | 날짜 | | 필수 |
| `interviewEndDate` | 날짜 | | 필수 |
| `finalResultAt` | 시간대 포함 일시 | | 필수 |

공백만 있는 문자열은 비어 있는 것으로 저장한다.

요청 예:

```json
{
  "publishStatus": "PUBLISHED",
  "generation": 15,
  "part": "BACKEND",
  "title": "코테이토 15기 백엔드 파트 모집",
  "regularSession": "매주 금요일 19시",
  "activityPeriod": "2027년 01월 ~ 2027년 06월",
  "content": "<p>모집 상세</p>",
  "applicationStartAt": "2027-01-02T00:00:00+09:00",
  "applicationEndAt": "2027-01-16T23:59:00+09:00",
  "documentResultAt": "2027-01-20T18:00:00+09:00",
  "interviewStartDate": "2027-01-23",
  "interviewEndDate": "2027-01-24",
  "finalResultAt": "2027-01-28T18:00:00+09:00"
}
```

성공(201)하면 `data` 에 `recruitmentId`(문자열)와 `publishStatus` 를 돌려준다.

### 공개 등록의 일정 순서

```text
접수 시작 < 접수 마감 < 서류 발표 < 면접 시작 ≤ 면접 종료 < 최종 발표
접수 마감은 현재 시각 이후
```

면접은 날짜만 받는다. 발표 일시는 한국 날짜로 바꿔 비교하고, 발표일과 면접일이 같으면 거절한다.

일시는 마이크로초 아래를 버린 뒤 검사하고 저장한다. 컬럼이 `DATETIME(6)` 이라, 버리지 않으면 검사를 통과한 두 시각이 DB 에서 같아질 수 있다.

### 에러

| 상태 | 코드 | 경우 |
|---|---|---|
| 400 | `COMMON-001` | 길이·범위·형식 오류, 본문 없음 (임시저장도 해당) |
| 400 | `RECRUITMENT-001` | 공개 등록에 필요한 값이 없음 |
| 400 | `RECRUITMENT-002` | 일정 순서가 어긋남 |
| 401 | `AUTH-001` 등 | 로그인 필요, 토큰 만료·무효 |
| 403 | `AUTH-002` | 운영진이 아님 |
| 403 | `AUTH-004` | 이용 제한 계정 |
| 403 | `AUTH-005` | CSRF 토큰 없음·오류 |

`RECRUITMENT-001`·`002` 는 처음 어긋난 항목 하나를 메시지로 알려준다. 예: `면접은 서류 합격 발표(01.20) 이후로 설정해 주세요.`

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| 등록과 임시저장을 API 하나로, `publishStatus` 로 구분 | 입력값이 같고 다른 것은 검사 범위뿐이다 | 엔드포인트 2개. 요청 형식이 중복된다 |
| 공개 조건 검사를 `RecruitmentDetails` 에 둠 | 임시저장은 필수값이 없어도 되고, 공고 수정에서도 같은 검사를 쓴다 | DTO 의 검증 어노테이션 그룹. 일정 순서 비교는 표현하기 어렵다 |
| 길이·범위 제한은 DTO 에 둠 | 임시저장에도 항상 적용된다. 길이는 DB 컬럼과 같다 | DB 제약에만 맡김. 500 오류가 난다 |
| 일시는 시간대를 받아 UTC 로 저장 | 서버와 DB 가 UTC 다 | 시간대 없이 받아 한국 시각으로 간주. 보내는 쪽이 잘못 보내도 알 수 없다 |
| 일시를 저장 정밀도(마이크로초)로 맞춘 뒤 검사 (PR 리뷰 반영) | 검사한 값과 저장되는 값이 같아야 한다 | 소수점 6자리를 넘는 입력을 거절. 정상적인 화면 입력에는 없는 값이라 오류 처리를 늘릴 이유가 없다 |
| 응답은 ID 와 게시 설정만 | 공고 내용은 상세 조회 API 의 몫이다 | 공고 전체 반환. 상세 응답 형식을 미리 정해야 한다 |

본문 길이 100,000자는 명세에 없어 정한 값이다.

## 검증

- `./gradlew clean build` → `test` 302개, 시간대별 회원 시간 테스트 8개 통과, 0개 실패.
- 단위 테스트 `RecruitmentDetailsTest`: 필수값, 일정 순서, 한국 날짜 비교, 빈 임시저장.
- 통합 테스트 `AdminRecruitmentIntegrationTest`: UTC 저장, 임시저장, 오류 코드, 제목 50자·51자, 권한·CSRF, Swagger 문서.
- `JwtLocalCorsIntegrationTest` 에 이 경로의 허용·거절 사례를 추가했다.
- 리뷰 반영 뒤 `./gradlew clean build` → `test` 303개, 시간대별 테스트 8개 통과, 0개 실패. 추가한 테스트는 수정 전에 실패하는 것을 확인했다.
- Swagger UI 나 실제 프론트에서 호출해 보지는 않았다.

## 남은 이슈

- **본문 HTML 을 서버에서 걸러내지 않는다.** 받은 그대로 저장하므로, 화면에 그릴 때 스크립트가 실행되지 않게 할 방법을 프론트와 정해야 한다.
- 저장한 임시저장 공고를 다시 열어 고치는 것은 공고 수정 API 에서 만든다.
- 추가 일정은 최신 시안에서 버튼이 빠져 받지 않는다.
- 추가 모집 안내창에 필요한 기존 공고 조회는 목록 API 에서, 본문 이미지 업로드는 파일 업로드 API 에서 만든다.
- 지원서 문항에 보여줄 OT 날짜를 저장할 곳이 아직 없다.

closes #60
