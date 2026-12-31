# ADMIN 구조와 기술 선택

## 기술

| 구분 | 사용 |
|---|---|
| 언어·프레임워크 | Java 17, Spring Boot 4.1.1 (Web MVC, Data JPA, Validation, Security) |
| DB | MySQL 8.4, Flyway |
| 인증 | Google OIDC. JDBC 세션(기본) 또는 JWT + Redis |
| 문서 | springdoc 3.1.1 |
| 테스트 | JUnit, Testcontainers |
| 빌드 | Gradle 9.9.2 |

## 패키지

```text
com.cotato.recruit
├── api/
│   ├── auth/                     # 로그인, 토큰
│   └── admin/{member, recruitment}/{controller, dto}
├── domain/
│   ├── recruitment/{entity, enums, repository, service}   # ★
│   ├── form/  file/              # ★ 엔터티만 있음
│   ├── member/  auth/
│   └── application/ review/ announcement/ content/ mail/
└── global/{common, config, exception}
```

의존은 Controller → Service → Repository 한 방향이다. Entity는 Controller 밖으로 내보내지 않고 DTO로 바꾼다.

## 요청 흐름

```text
SecurityConfig        로그인 여부, CSRF
  → Controller        @Valid 검증, DTO 변환
  → Service           requireOperator(), 트랜잭션, 행 잠금
  → Entity            지금 상태에서 되는 작업인지 판단
```

## 설계 결정

| 결정 | 이유 |
|---|---|
| 운영진 확인을 서비스에서 함 | 요청할 때의 DB 권한을 봐야 강등이 바로 반영된다 |
| 모집 상태를 계산 | 시각이 지나면 자동으로 바뀌어야 한다 |
| 공고 삭제는 `deleted_at` | 제출된 지원서가 공고를 참조한다 |
| 공고 변경은 행 잠금 + 수정만 `version` | 동시 요청을 차례로 처리하고, 오래된 화면의 덮어쓰기를 막는다 |
| 조회 서비스를 따로 둠 (`RecruitmentQueryService`) | 상태 계산, 건수, 이름 조회가 변경 로직과 다르다. 다른 도메인에 강제하는 규칙은 아니다 |
| 양식을 버전마다 JSON 한 건으로 저장 | 5단계를 한 번에 저장하고, 지원서가 시작 시점의 버전을 계속 써야 한다 |

API별 선택은 이슈 문서([60](../backend/60-recruitment-create.md), [62](../backend/62-recruitment-query.md), [64](../backend/64-recruitment-manage.md))에 있다.

## 새 어드민 API를 만들 때

빠뜨리면 호출이 막히거나 문서에 안 나온다.

- [ ] `SecurityConfig`에 메서드와 경로 추가. 빠지면 `denyAll`이라 막힌다
- [ ] 서비스에서 `requireOperator()` 호출
- [ ] `CorsConfig`의 로컬 HTTPS 프론트 규칙에 경로·메서드 추가
- [ ] `SwaggerConfig` 문서 그룹, `AuthOpenApi`의 Bearer 표시
- [ ] `ErrorCode` 추가 (`도메인-일련번호`)
- [ ] 통합 테스트: 권한·CSRF·CORS·Swagger. 기존 테스트의 경로 목록 기대값도 갱신

## 파일 업로드를 만들 때 ⬜

| 항목 | 내용 |
|---|---|
| 저장 위치 | Cloud Storage 버킷 `cotato-recruit-v2-files`. 서버 계정의 읽기·쓰기·삭제는 확인함 ([인프라](../infra/architecture.md)) |
| 의존성 | GCS 라이브러리가 `build.gradle`에 없다 |
| 앱 업로드 제한 | 설정이 없어 Spring 기본값(파일 1MB)이다. 올려야 한다 |
| Nginx 업로드 제한 | 설정이 없어 기본값(1MB)이다. `client_max_body_size`를 올리고 서버에 직접 복사해야 한다 |
| 로컬 개발·테스트 | 버킷 없이 돌릴 방법을 정해야 한다 |
| 방식 | 노션 초안: 서버가 받아 저장한다(`POST /api/admin/files`). 공개 이미지는 `GET /api/files/{fileId}` 로 내려준다 |
