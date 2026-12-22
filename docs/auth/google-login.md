# Google 단일 로그인

Google OIDC 인증 후 내부 회원을 생성·조회하고, MySQL Spring Session JDBC로 로그인 상태를 유지한다.
회원 목록·권한 변경·변경 이력·마스터 초기 설정은 이 변경에 포함하지 않는다.

## 실행 준비

1. MySQL 8.4에 로컬 DB와 사용자를 준비한다. 테이블은 Flyway가 생성한다.
2. `.env.example`을 `.env`로 복사하고 DB 설정과 아래 값을 채운다. `.env`는 커밋하지 않는다.
3. Google Cloud Console에서 웹 애플리케이션 OAuth 클라이언트를 만들고 `GOOGLE_REDIRECT_URI`와 정확히 같은 승인된 리디렉션 URI를 등록한다.
4. `./gradlew bootRun`으로 실행한다. 기본 로컬 콜백은 `http://localhost:8080/login/oauth2/code/google`이다.

| 환경 변수 | 의미 |
| --- | --- |
| `GOOGLE_CLIENT_ID` | 서버의 Google OAuth 클라이언트 ID |
| `GOOGLE_CLIENT_SECRET` | 서버 전용 비밀 값 |
| `GOOGLE_REDIRECT_URI` | Google에 등록한 백엔드 콜백 URL |
| `FRONTEND_BASE_URL` | 프론트엔드 origin. 로컬 기본값은 `http://localhost:3000` |

운영 프로필에는 `GOOGLE_REDIRECT_URI`, `FRONTEND_BASE_URL`을 명시한다. 운영 콜백과 프론트엔드는 HTTPS를 사용한다.
운영 compose도 위 변수를 앱 컨테이너에 전달한다. MySQL만 실행하는 경우에는 OAuth 값이 필요하지 않다.
현재 쿠키 정책은 같은 사이트의 프론트엔드와 API 배포를 전제로 한다.

## 처리 경로

```text
그림 1. 브라우저부터 회원·세션 저장까지

브라우저 → GET /oauth2/authorization/google?returnTo=/mypage
    │         GoogleLoginStartFilter: 복귀 경로 검증
    │         GoogleAuthorizationRequestRepository: state·복귀 경로·시각 저장
    ▼
Google 인증 화면 ← 302 (state / nonce / S256 PKCE)
    │ 사용자 동의
    ▼
GET /login/oauth2/code/google?code=...&state=...
    │ Spring Security: state·code 교환·ID Token 검증
    ▼
GoogleOidcUserService → MemberLoginService.login()
    │                    ┌─ MySQL 회원 트랜잭션 ───────────────┐
    │                    │ sub UNIQUE로 원자적 INSERT/UPDATE │
    │                    │ 신규 MEMBER / 기존 role·status 유지│
    │                    │ ACTIVE 확인 → COMMIT              │
    │                    └───────────────────────────────────┘
    ▼
GoogleLoginHandler → 내부 회원 principal로 교체 → 별도 JDBC 세션 저장
    │ 세션 ID 교체 / Google 공급자 토큰 제거
    ▼
302 프론트엔드 복귀 → 새 CSRF 조회 → GET /api/auth/me
```

Google sub로 계정을 연결한다. 이메일이 같아도 sub가 다르면 다른 회원이다.
기존 회원의 이메일·표시명·로그인 시각만 갱신하며 운영 역할과 차단 상태는 덮어쓰지 않는다.
MySQL upsert는 같은 sub의 동시 가입을 직렬화하고, 기존 행 갱신 시 version을 증가시킨다.
`MemberRepository`의 네이티브 갱신과 일반 JPA 갱신 모두 version 규칙을 유지해야 한다.

```text
그림 2. 세션에 보관하는 정보와 현재 권한 조회

OAuth 콜백 처리 중                   응답 전 세션 최종 상태
┌───────────────────────┐           ┌─────────────────────────┐
│ GoogleMemberUser      │           │ SecurityContext         │
│ Google claims·ID Token│ ──교체──▶ │ MemberPrincipal(id=42)  │
└───────────────────────┘           │ credentials=null        │
                                   │ authorities=[]          │
                                   └───────────┬─────────────┘
                                               │ JDBC 저장
                                      SPRING_SESSION_ATTRIBUTES

다음 GET /api/auth/me
  세션 principal.id=42
       ▼
  MemberLoginService.currentMember(42)
       ▼ 짧은 READ COMMITTED 조회
  MySQL members의 현재 role·status
       ├─ ACTIVE  → 현재 회원 DTO
       └─ BLOCKED → AUTH-004 (403)
```

역할·이메일·Google 토큰을 로그인 세션의 내부 principal에 복사하지 않는다.
`/me`는 현재 DB 값을 반환한다. 이번 변경에서 나머지 모집·ADMIN API는 기본 거부한다.

## Swagger와 연동 환경

Swagger UI는 API 서버의 `/swagger-ui/index.html`에서 연다. 상단 목록으로 기능을 전환한다.
OpenAPI JSON은 같은 서버의 `/v3/api-docs`(전체), `/v3/api-docs/auth`(인증), `/v3/api-docs/members`(회원)에 제공한다.

| 구분 | 로컬 | 배포 후 |
| --- | --- | --- |
| Swagger UI | [로컬 문서](http://localhost:8080/swagger-ui/index.html) | [배포 문서](https://recruit-api.cotato.kr/swagger-ui/index.html) |
| FRONTEND_BASE_URL | `http://localhost:3000` | `https://recruit.cotato.kr` |
| GOOGLE_REDIRECT_URI | `http://localhost:8080/login/oauth2/code/google` | `https://recruit-api.cotato.kr/login/oauth2/code/google` |

서버의 `.env`에는 해당 환경의 웹 클라이언트 ID·Secret과 위 두 URL을 함께 설정한다.
배포 스크립트가 읽는 서버의 `docker-compose.prod.yml`에도 네 환경변수를 전달하는 설정이 있어야 한다.
로컬용과 운영용 클라이언트를 구분하며, 프론트엔드와 공유하는 것은 Swagger 주소와 API 주소다.

브라우저에서 확인하는 순서:

1. 인증 문서의 **Google 로그인 시작** 링크를 새 탭에서 연다. 이 경로와 Google 콜백은 페이지 이동 전용이다.
2. 같은 브라우저의 회원 문서에서 `GET /api/auth/me`를 실행한다. 세션 쿠키는 브라우저가 자동으로 전송한다.
3. 인증 문서에서 `GET /api/auth/csrf`를 실행한 뒤 `data.token`을 로그아웃 요청의 `X-CSRF-TOKEN` 헤더에 넣는다.
4. `POST /api/auth/logout` 성공 후 회원 정보가 401로 바뀌는지 확인한다.

로그인 후 복귀할 출처는 `FRONTEND_BASE_URL` 한 곳이다. CORS는 이 출처와 팀의 로컬·운영 프론트 주소를 허용한다.
브라우저의 SameSite=Lax 정책은 CORS와 별도다. 세션을 확인할 때는 로컬끼리 또는 같은 사이트의 HTTPS 도메인끼리 연결한다.

Google에 등록하는 URI는 백엔드의 `/login/oauth2/code/google`이다. 프론트 화면은 로그인 시작 시
`/oauth2/authorization/google?returnTo=/mypage`처럼 상대 경로로 지정한다. 생략하면 홈으로 복귀한다.
허용 범위 밖의 새 화면은 `LoginRedirectPolicy`와 경로 테스트를 함께 변경한다. Google에 등록하는 콜백은 그대로 유지한다.

Swagger에서 로그아웃이 403이면 응답 본문을 구분한다.

| 응답 | 확인할 항목 |
| --- | --- |
| `Invalid CORS request` | HTTPS 프록시가 원래 Host와 `X-Forwarded-Proto: https`를 전달하고, 운영 앱이 전달 헤더를 적용하는지 확인한다. 프록시는 클라이언트가 보낸 전달 헤더를 제거하거나 덮어써야 한다. |
| `AUTH-005` | 같은 브라우저에서 로그인 **이후** 발급받은 최신 CSRF 토큰을 요청 헤더에 넣었는지 확인한다. |

## 프론트엔드 연동

| 요청 | 동작 |
| --- | --- |
| `GET /oauth2/authorization/google` | 브라우저 전체 이동으로 로그인 시작 |
| `GET /api/auth/csrf` | `data.headerName`, `data.token` 조회. 비로그인도 가능 |
| `GET /api/auth/me` | 로그인 회원 정보. 비로그인은 JSON 401 |
| `POST /api/auth/logout` | 최신 CSRF 헤더 필요. 현재 세션만 무효화 |

로그인 시작은 fetch로 호출하지 않는다. CORS 요청을 사용하는 프론트엔드는 API 호출에 `credentials: 'include'`를 적용한다.
로그인 성공 후 CSRF 토큰을 다시 받아 상태 변경 요청에 넣는다. 로그인 이전 토큰은 사용할 수 없다.
로그아웃 응답의 `data.loggedOut`은 true이며, 프론트엔드 회원 캐시도 제거한다.

`returnTo`는 `/`, `/recruitments`, `/mypage`, `/admin`과 해당 하위 경로만 허용한다.
외부 URL·프로토콜 상대 URL·역슬래시·dot segment·인코딩된 경로·fragment는 거부한다.
동일 브라우저 세션의 인증 요청은 최신 1개만 유지한다. 인증 요청은 5분, 로그인 세션 유휴 만료는 60분이다.

개발 쿠키는 `RECRUIT_SESSION`, 운영 쿠키는 `__Host-RECRUIT_SESSION`이다.
운영 쿠키에는 Secure가 적용되며 공통으로 HttpOnly, SameSite=Lax, Path=/을 사용한다.

## 실패와 재시도

```text
그림 3. 저장·응답 경계와 복구

Google 검증 실패 / state 불일치 / 인증 요청 만료
  → 회원 처리 전에 중단 → 고정 오류 코드로 로그인 화면 복귀

회원 upsert → BLOCKED 확인
  → RecruitException → 회원 트랜잭션 ROLLBACK
  → 기존 프로필·role·version 유지 → AUTH-004로 복귀

회원 COMMIT 완료 → 세션 저장 또는 브라우저 응답 실패
  → 계정 생성 결과까지 되돌리는 단일 트랜잭션은 아님
  → Google 로그인을 새로 시작
  → 동일 sub의 기존 회원 조회·갱신 → 새 세션 발급

정상 로그인 → 최신 CSRF로 POST /api/auth/logout
  → 세션 무효화 → JDBC 속성 삭제 → 세션 쿠키 만료
  → 이후 /me는 401
```

콜백 실패는 `/login?authError=...`로 복귀한다. 원본 Google 오류·토큰·code를 URL에 전달하지 않는다.

| 코드 | 의미 |
| --- | --- |
| `OAUTH-001` | 사용자 취소 |
| `OAUTH-002` | state 또는 인증 요청 문제 |
| `OAUTH-003` | 토큰·필수 Google 정보 검증 실패 |
| `AUTH-004` | 이용 제한 계정 |
| `COMMON-005` | 로그인 저장 처리 중 일시적 장애 |
| `AUTH-001` | API 로그인 필요 (401) |
| `AUTH-002` | API 접근 거부 (403) |
| `AUTH-005` | CSRF 검증 실패 (403) |

## 자동·수동 검증 구분

`./gradlew test`는 Docker가 필요하다. Testcontainers의 격리 MySQL 8.4를 사용하므로 개인 로컬 DB를 변경하지 않는다.
HTTP 테스트는 루프백 대체 OIDC 서버와 테스트용 키를 사용한다. Spring Security의 실제 code 교환·PKCE·서명·issuer·audience·nonce·만료 검증과 JDBC 세션 경로를 실행한다.
테스트 서버가 `role=MASTER` claim을 제공해도 신규 서비스 회원은 MEMBER로 생성되는지 확인한다.

프록시 회귀 테스트는 운영 설정에서 `server.forward-headers-strategy`만 읽고, 내부 HTTP 요청에 HTTPS 전달 헤더를 붙여 로그아웃과 JDBC 세션 삭제를 검사한다.
실제 Google 동의 화면, 실제 클라이언트 자격 증명, 운영 TLS 종단·프록시 구성·브라우저 쿠키 동작은 자동 테스트의 검증 범위가 아니다.
수동 확인 시 실제 환경 값을 준비한 뒤 브라우저에서 로그인 시작·복귀·새 CSRF·내 정보·로그아웃 순서로 확인한다.
