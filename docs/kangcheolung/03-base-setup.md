# 공통 기본 설정 (이슈 #3 · PR #4)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-11-23, `develop` |
| 브랜치 | `feat/3-base-setup` |
| 커밋 | `e3cebea` 버전·의존성, `bc853d8` Swagger, `2b60ac7` 응답·예외, `a757590` BaseEntity, `7062eba` CORS·Security, `ccf399e` prod DB |
| 변경 | 13개 파일, +410 / -1 |

## 배경

도메인을 만들기 전에 모든 API 가 같이 쓸 것(응답 형식, 예외 처리, 생성·수정 시각, CORS, Security, API 문서)을 먼저 정해야 했다.
이것이 없으면 도메인마다 응답 모양과 에러 처리가 달라진다. 연습용 도메인(Book 등)은 만들지 않았다.

## 구현 내용

### Spring Boot 버전

`4.2.0` → `4.1.1` 로 낮췄다. 4.2.0 은 `.0` 버전이고 springdoc 과의 호환 근거가 부족했다. 3.5.x 는 2026-06 에 OSS 지원이 끝나 고르지 않았다.
추가 의존성: `spring-boot-starter-security`, `springdoc-openapi-starter-webmvc-ui:3.1.1`.

### 패키지 구조

```text
com.cotato.recruit.global
├── common/entity/BaseEntity
├── common/response/{ApiResponse, ErrorResponse, ResponseUtils}
├── config/{SwaggerConfig, CorsConfig, SecurityConfig}
└── exception/{ErrorCode, RecruitException, GlobalExceptionHandler}
```

### 요청 처리 흐름

```text
요청 → Security 필터(CORS 포함) → Controller
         ├─ 성공: ResponseUtils.ok / created → ApiResponse
         └─ 예외: GlobalExceptionHandler → ErrorResponse
```

### 성공 응답 `ApiResponse`

```json
{
  "success": true,
  "status": 200,
  "data": { },
  "timestamp": "2026-10-01 09:00:00"
}
```

- `data` 가 `null` 이면 필드 자체를 뺀다 (`@JsonInclude(NON_NULL)`).
- `timestamp` 의 형식은 `yyyy-MM-dd HH:mm:ss`. 값은 `LocalDateTime.now()` 라서 **JVM 의 기본 시간대**를 따른다.
  운영 이미지는 `TZ=Asia/Seoul` 이라 한국 시간이고, 로컬에서는 그 컴퓨터의 시간대다. 시간대 정보가 없는 `LocalDateTime` 은 `@JsonFormat(timezone = "Asia/Seoul")` 로 변환되지 않는다.
- 컨트롤러에서는 `ResponseUtils.ok(data)`(200), `ResponseUtils.created(data)`(201) 를 쓴다.

### 실패 응답 `ErrorResponse`

```json
{
  "success": false,
  "status": 404,
  "code": "COMMON-003",
  "message": "리소스를 찾을 수 없습니다.",
  "method": "GET",
  "path": "/nope",
  "timestamp": "2026-10-01 09:00:00"
}
```

어떤 요청이 실패했는지 바로 알 수 있게 `method`, `path` 를 담는다. 스택트레이스 같은 내부 정보는 담지 않는다.

### 에러 코드와 예외

`ErrorCode` enum 하나에 HTTP 상태, 코드(`도메인-일련번호`), 메시지를 모은다. 예외 클래스를 상황마다 만들지 않고 `RecruitException(ErrorCode)` 하나를 던진다.

```java
throw new RecruitException(ErrorCode.COMMON_BAD_REQUEST);
```

| 상황 | 상태 | 코드 |
|---|---|---|
| `@Valid` 검증 실패 (첫 필드 오류 메시지를 담음) | 400 | `COMMON-001` |
| 본문 읽기 실패, 타입 불일치 | 400 | `COMMON-001` |
| 없는 경로 | 404 | `COMMON-003` |
| 지원하지 않는 메서드 | 405 | `COMMON-004` |
| `RecruitException` | ErrorCode 에 따름 | ErrorCode 에 따름 |
| 그 밖의 예외 (`ERROR` 로그) | 500 | `COMMON-002` |

처음에는 모든 예외를 500 으로 처리해서 없는 경로도 500 이 나왔다. 404·405 핸들러를 추가해 고쳤다.

### `BaseEntity`

```java
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseEntity {
    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
```

`RecruitApplication` 에 `@EnableJpaAuditing` 을 붙여야 값이 채워진다. `nullable = false` 는 마이그레이션 SQL 의 제약과 맞춰야 한다.

### CORS 와 Security (당시 설정)

- 허용 출처는 `http://localhost:3000` 하나. `allowCredentials(true)` 라서 `*` 를 쓸 수 없고 출처를 명시한다.
- Security 는 CSRF, 세션, 기본 로그인 화면, HTTP Basic 을 끄고 **모든 요청을 허용**했다. 인증 방식이 정해지기 전의 임시 설정이었다.
- CORS 설정은 `CorsConfigurationSource` 빈 하나만 둔다. Security 의 CORS 필터가 전체 요청에 적용되므로 `addCorsMappings` 를 따로 두지 않는다.

### 운영 DB 설정 (`application-prod.yml`)

`PROD_DB_URL`, `PROD_DB_USERNAME`, `PROD_DB_PASSWORD` 를 받는다. 로컬의 `DB_*` 와 이름이 달라서, 로컬에서 prod 프로필로 띄워도 로컬 DB 로 붙지 않는다.

## API 명세

이 PR 에는 업무 API 가 없다. 확인용으로 열린 것은 아래와 같다.

| 메서드 | URL | 설명 |
|---|---|---|
| GET | `/swagger-ui/index.html` | API 문서 화면 |
| GET | `/v3/api-docs` | OpenAPI JSON |
| GET | `/actuator/health` | 상태 확인 |

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| Spring Boot 4.1.1 | 안정성과 springdoc 호환 | 4.2.0, 3.5.x |
| 예외 클래스 하나 + ErrorCode | 에러 목록이 한곳에 모인다 | 상황별 예외 클래스 |
| `permitAll` | 로그인 방식이 정해지기 전이었다 | 처음부터 화이트리스트 |
| 응답에 `method`, `path` | 디버깅이 쉽다 | 코드와 메시지만 |

## 검증

| 확인 | 결과 |
|---|---|
| `./gradlew build` | 성공, 테스트 1개 |
| prod 프로필 + `PROD_DB_*` 로 테스트 | 1개 통과. 변수가 없으면 실패(의도) |
| Swagger UI, api-docs, health | 200 |
| `GET /nope` / `POST /v3/api-docs` | 404 `COMMON-003` / 405 `COMMON-004` |
| CORS preflight | `localhost:3000` 허용, 다른 출처 403 |

컨트롤러가 없어 `ApiResponse` 성공 응답, `RecruitException`, `@Valid` 메시지는 이 PR 에서 실제 호출로 확인하지 못했다. → #8 에서 임시 컨트롤러로 확인했다.

## 이후 변경

- ~~예외 메시지가 응답에 반영되지 않는 문제, 필수 파라미터 누락 500~~ 해결됨 (#8)
- ~~`SecurityConfig` 를 화이트리스트로, 401/403 처리~~ 해결됨 (팀원의 #25: `denyAll` + 허용 목록, CSRF, JDBC 세션, `AUTH-001`·`002`·`004`·`005`). **새 API 는 기본이 차단이라 `SecurityConfig` 에 열어 줘야 한다.**
- ~~배포 프론트 도메인 CORS~~ 해결됨 (#22, #25: `https://recruit.cotato.kr`, `http://localhost:3000`, `FRONTEND_BASE_URL`)
- ~~첫 마이그레이션~~ 해결됨 (#25)
- Swagger 문서는 #25 에서 인증·회원으로 나눠 제공한다.

## 남은 이슈

- 운영 Swagger 는 개발·QA 동안 열어 두고 모집 전에 차단한다.
- `service/command·query` 분리, `converter` 사용 여부는 팀에서 정해야 한다.

closes #3
