# 모집 공고 목록·상세 조회 API (이슈 #62 · PR #63)

| 항목 | 내용 |
|---|---|
| 작성 | 2026-12-28 |
| 브랜치 | `feat/62-recruitment-query` → `develop` |
| 커밋 | `62e8c7c` (기능), `fbda472` (테스트) |
| 명세 | 5.2.1 ~ 5.2.1.2 모집 공고 목록, 탭·필터·검색, 모집 상태 |
| 변경 | `GET /api/admin/recruitments`, `GET /api/admin/recruitments/{recruitmentId}`, 에러 코드 `RECRUITMENT-003` |

## 배경

운영진의 "모집 공고 관리" 화면은 건수 카드와 공고 표가 필요하고, 수정 화면은 저장해 둔 입력값을 다시 불러와야 한다.
공고 등록은 [60-recruitment-create.md](60-recruitment-create.md) 에서 만들었다. 마이그레이션은 추가하지 않았다.

## 구현 내용

### 요청이 지나가는 순서

```text
AdminRecruitmentController   조회 조건 받기
RecruitmentQueryService      운영진 권한 확인 → 공고 읽기 → 상태 계산·거르기·정렬
                             → 지원자 수, 등록자·수정자 이름을 한 번씩 모아 읽기
Recruitment.statusAt         모집 상태 계산
```

| 클래스 | 역할 |
|---|---|
| `api/admin/recruitment/controller/AdminRecruitmentController` | 목록·상세 엔드포인트와 Swagger 설명 |
| `api/admin/recruitment/dto/RecruitmentListResponse` | 건수와 목록 항목. 본문은 담지 않는다 |
| `api/admin/recruitment/dto/RecruitmentDetailResponse` | 수정 화면에 채울 입력값 전체 |
| `domain/recruitment/service/RecruitmentQueryService` | 조회 전용 서비스 |
| `domain/recruitment/repository/ApplicantCountRepository` | 공고별 지원자 수 읽기 |
| `domain/recruitment/entity/Recruitment` | `statusAt`, `daysLeftAt`, `isClosedEarly` 추가 |

함께 고친 설정:

| 파일 | 내용 |
|---|---|
| `SecurityConfig` | 두 `GET` 경로는 로그인 필요 |
| `CorsConfig` | 로컬 HTTPS 프론트에서 두 경로의 `GET` 허용 |
| `AuthOpenApi` | 경로의 모든 메서드에 Bearer 인증 표시 |

## API 명세

권한: 이용 중(ACTIVE)인 ADMIN·MASTER.

### `GET /api/admin/recruitments`

조건은 모두 선택이며 함께 적용한다.

| 조건 | 값 |
|---|---|
| `part` | `PRODUCT_MANAGER`, `DESIGN`, `FRONTEND`, `BACKEND` |
| `status` | `DRAFT`, `SCHEDULED`, `OPEN`, `CLOSED` |
| `generation` | 기수 |
| `keyword` | 제목 부분 검색. 앞뒤 공백을 지우고 대소문자를 구분하지 않는다 |

응답 `data`:

| 필드 | 내용 |
|---|---|
| `summary` | `totalCount`, `scheduledCount`, `openCount`, `closedCount`, `draftCount` (전체 기준) |
| `content[]` | `recruitmentId`, `generation`, `part`, `recruitmentType`, `title`, `publishStatus`, `status`, `daysLeft`, `closedEarly`, `applicationEndAt`, `applicantCount`, `createdAt`, `createdByName`, `updatedAt`, `updatedByName` |

### `GET /api/admin/recruitments/{recruitmentId}`

등록 입력값(`generation`, `part`, `recruitmentType`, `title`, `regularSession`, `activityPeriod`, `content`, 일정 6개)과
`publishStatus`, `status`, `daysLeft`, `closedEarly`, `applicantCount` 를 돌려준다.

### 모집 상태

| 상태 | 조건 |
|---|---|
| `DRAFT` | 임시저장 |
| `SCHEDULED` | 공개했고 접수 시작 전 |
| `OPEN` | 접수 시작 시각부터 마감 시각 전까지 |
| `CLOSED` | 마감 시각이 됐거나 조기 마감 |

`daysLeft` 는 `OPEN` 일 때만 있고, 한국 날짜로 마감일까지 남은 날 수다. 마감 당일은 `0` 이다.

### 에러

| 상태 | 코드 | 경우 |
|---|---|---|
| 400 | `COMMON-001` | 잘못된 조회 조건, 숫자가 아닌 공고 ID |
| 401 | `AUTH-001` 등 | 로그인 필요, 토큰 만료·무효 |
| 403 | `AUTH-002` | 운영진이 아님 |
| 403 | `AUTH-004` | 이용 제한 계정 |
| 404 | `RECRUITMENT-003` | 없는 공고, 삭제한 공고 |

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| 모집 상태를 저장하지 않고 조회할 때 계산 | 시각이 지나면 자동으로 바뀌어야 한다 | 상태 컬럼과 예약 작업. 어긋날 수 있다 |
| 공고를 모두 읽은 뒤 애플리케이션에서 거름 | 건수가 전체 기준이라 어차피 모두 필요하고, 공고는 기수마다 몇 건이다 | 상태 조건을 쿼리로 옮김. 상태 규칙이 두 곳에 생긴다 |
| 페이지를 나누지 않음 | 시안에 페이지 번호가 없다 | 회원 목록 같은 페이지 응답 |
| 지원자 수를 공고 ID 목록으로 한 번에 조회 | 공고마다 조회하면 쿼리가 늘어난다 | 공고마다 `count` |
| 지원자 수 조회를 모집 공고 도메인에 둠 | 지원서 저장소는 지원하기 담당이 만든다 | 지원서 저장소에 추가. 파일이 겹칠 수 있다 |
| 일시는 UTC 로 응답 | 기존 회원 API 와 같다 | 한국 시각으로 변환해 응답 |

명세·시안에 없어 정한 것: 건수는 검색·필터와 무관한 전체 기준, 정렬은 파트 순·등록 순(파트 없는 임시저장은 뒤), 지원자 수는 제출한 지원서만.

## 검증

- `./gradlew clean build` → `test` 318개, 시간대별 회원 시간 테스트 8개 통과, 0개 실패.
- 단위 테스트 `RecruitmentStatusTest`: 접수 시작·마감 경계, 임시저장, 조기 마감, 한국 날짜 기준 D-N.
- 통합 테스트 `AdminRecruitmentQueryIntegrationTest`: 건수와 정렬, 조건 조합, 지원자 수, 상세 값, 404·400, 권한, Swagger 문서.
- 기존 테스트 2곳의 기대값을 고쳤다: 공고 경로의 CORS 허용 메서드 `GET,POST`, Swagger 그룹의 경로 목록.
- 커밋 전 한 번은 `JwtLocalCorsIntegrationTest` 5개가 테스트용 Redis 접속 실패로 실패했고, 다시 실행해 모두 통과했다. 원인은 확정하지 못했다.
- Swagger UI 나 실제 프론트에서 호출해 보지는 않았다.

## 남은 이슈

- 조기 마감, 다시 모집, 수정, 삭제는 다음 작업이다.
- 공고가 많아지면 DB 에서 거르고, 목록에서 본문을 읽지 않도록 바꾼다.
- 임시저장 공고의 `applicantCount` 는 `0` 이다. 시안처럼 `-` 로 보이게 하는 것은 프론트가 처리한다.

closes #62
