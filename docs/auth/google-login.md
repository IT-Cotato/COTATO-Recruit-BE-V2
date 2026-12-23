# Google 단일 로그인

Google OIDC로 신원을 확인하고 MySQL의 회원을 생성·조회한다. `jwt`와 `redis`를 함께 활성화하면 [JWT 인증 연동](#jwt-인증-연동)을 사용한다. 기본 환경은 기존 Spring Session JDBC 인증을 유지한다.
신규 회원은 `MEMBER`로 가입한다. [최초 마스터 지정](master-bootstrap.md)은 별도 운영 명령으로 수행한다. 운영진과 마스터는 [회원 목록](#운영진-회원-목록)을 조회하고 [다른 회원의 권한](#회원-권한-변경)을 변경하거나 [변경 이력](#회원-권한-변경-이력)을 확인할 수 있다.

## 실행 준비

`./gradlew bootRun`은 JVM 기본 시간대를 UTC로 지정한다. IDE나 JAR로 직접 실행하면 `-Duser.timezone=UTC`를 VM 옵션으로 지정한다. 회원 `createdAt`은 UTC, 공통 응답 `timestamp`는 한국 시간이다. [시간대 실행·전환 기준](member-time-repair.md#앱-실행과-응답-시각)을 참고한다.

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
| `LOCAL_FRONTEND_BASE_URL` | 선택 사항. JWT 인증 API의 로컬 HTTPS 출처와 `client=local` 복귀 주소를 함께 활성화한다. 기본값은 비활성화 |

운영 프로필에는 `GOOGLE_REDIRECT_URI`, `FRONTEND_BASE_URL`을 명시한다. 운영 콜백과 프론트엔드는 HTTPS를 사용한다.
운영 compose도 위 변수를 앱 컨테이너에 전달한다. MySQL만 실행하는 경우에는 OAuth 값이 필요하지 않다.
현재 쿠키 정책은 같은 사이트의 프론트엔드와 API 배포를 전제로 한다.

## JWT 인증 연동

[Redis](redis.md)와 [서명 키 두 쌍](jwt.md)을 준비하고 `SPRING_PROFILES_ACTIVE=local,jwt,redis ./gradlew bootRun`으로 실행한다.
운영에서는 [JWT 전환과 복구](production-jwt.md)에 따라 Redis와 서명 키를 준비하고 앱을 전환한다. 운영용 Compose가 컨테이너의 PEM 경로를 지정한다.
기존 세션 쿠키는 JWT 모드에서 인증 수단으로 인정하지 않는다. 전환 시 다시 로그인한다.

```text
브라우저                    API                         저장소
   │ ① Google 로그인 시작    │                             │
   ├───────────────────────▶│ state·nonce·PKCE 및 복귀 정보 ▶ JDBC 임시 세션
   │◀── Google로 302 ───────┤                             │
   │ ② Google 콜백          │                             │
   ├───────────────────────▶│ OIDC 검증·회원 갱신 ──────▶ MySQL
   │                        │ 원래 ID로 임시 세션 폐기 ──▶ JDBC
   │                        │ startLogin(memberId) ─────▶ Redis 세대 1
   │◀── Refresh 쿠키 + 302 ─┤                             │
   │ ③ GET /api/auth/csrf   │                             │
   │◀── CSRF 쿠키·헤더 값 ──┤                             │
   │ ④ POST /api/auth/refresh + CSRF 헤더                 │
   ├───────────────────────▶│ refresh(raw) ─────────────▶ 세대 1 → 2
   │◀── Access + 회원 + 새 쿠키 ┤                          │
   │ ⑤ (선택) GET /api/auth/me + Bearer                   │
   ├───────────────────────▶│ authenticate(raw) ────────▶ 회원 + 로그인 확인
   │◀── 회원 정보 ──────────┤                             │
   │ ⑥ POST /api/auth/logout + CSRF 헤더                  │
   ├───────────────────────▶│ logout(raw) ──────────────▶ 해당 sid 폐기
   │◀── 쿠키 만료·성공 ─────┤                             │
```

### 프론트 및 Swagger 사용 순서

1. 브라우저 전체 이동으로 `GET /oauth2/authorization/google?returnTo=/mypage`를 연다. Google의 승인된 리디렉션 URI는 계속 백엔드의 `/login/oauth2/code/google`이다. 프론트 복귀 URL에는 서비스 토큰을 넣지 않는다.
2. 복귀하거나 새로고침하면 `GET /api/auth/csrf`로 새 `data.headerName`과 `data.token`을 받는다. 로그인 전 CSRF는 버린다.
3. `POST /api/auth/refresh`에 `X-CSRF-TOKEN` 헤더를 보낸다. 요청 본문은 없다. `data.accessToken`은 메모리에만 보관한다. `data.tokenType`은 Bearer, `data.expiresIn`은 기본 900초이다. 브라우저는 Refresh 쿠키를 자동 교체한다.
4. 로그인 직후에는 `data.member`로 화면을 구성한다. `memberId`(문자열), `displayName`, `email`, `role`, `status`, `version`, `createdAt`은 재발급 시 조회한 내 정보이다. 권한은 서버가 요청마다 다시 확인한다. 이후 별도로 최신 정보가 필요하면 `GET /api/auth/me`에 `Authorization: Bearer <accessToken>`을 전송한다. Swagger에서는 회원 그룹의 **Authorize → bearerAuth**에 Access 값만 입력한다.
5. `POST /api/auth/logout`은 Refresh 쿠키와 CSRF 헤더로 호출한다. 정상 응답은 `data.loggedOut=true`이다. 서버가 두 쿠키를 만료시키며 프론트에서는 Access·CSRF와 회원 캐시를 지운다.

다른 출처에서 쿠키를 주고받는 요청에는 `credentials: 'include'`를 지정한다. JWT 모드는 기본적으로 `FRONTEND_BASE_URL`만 허용하며 프론트와 API는 같은 사이트에 둔다.
로컬 쿠키는 `RECRUIT_REFRESH`와 `RECRUIT_CSRF`이다. 운영에서는 두 이름에 `__Host-` 접두어가 붙고 Secure를 설정한다.
두 쿠키 모두 HttpOnly, SameSite=Lax, Path=/이며 Domain을 설정하지 않는다. Refresh 쿠키의 수명은 최초 만료 시각까지 남은 시간이다.

### JWT 인증 API의 로컬 HTTPS 출처

백엔드에서 `LOCAL_FRONTEND_BASE_URL=https://local-recruit.cotato.kr:3000`을 지정하면 아래 경로에만 해당 출처를 추가로 허용한다. 생략하거나 비우면 비활성화된다. 다른 주소를 입력하면 설정 검증에 실패한다. 운영 Compose에서 `.env` 변경을 반영하려면 앱 컨테이너를 재생성한다.

| 요청 | 로컬 CORS 사전 요청에서 허용하는 헤더 |
| --- | --- |
| `GET /api/auth/csrf` | `Content-Type` |
| `GET /api/auth/me`, `GET /api/admin/members` | `Authorization`, `Content-Type` |
| `GET /api/admin/members/role-histories` | `Authorization`, `Content-Type` |
| `PATCH /api/admin/members/{memberId}/role` | `Authorization`, `Content-Type`, `X-CSRF-TOKEN` |
| `POST /api/auth/refresh`, `POST /api/auth/logout` | `X-CSRF-TOKEN`, `Content-Type` |

같은 브라우저 프로필에서 두 프론트가 같은 API의 Refresh 쿠키를 공유한다. 운영 API에 연결하는 경우 개발 전용 프로필과 테스트 계정을 사용하고, 연동이 끝나면 추가 출처 설정을 제거한다.

### 운영진 회원 목록

Swagger의 **관리자 · 회원** 그룹(`/v3/api-docs/admin-members`)에서 `GET /api/admin/members`를 확인한다.
JWT 모드에서는 `Authorization: Bearer {accessToken}`을 보내고 세션 모드에서는 로그인 쿠키를 사용한다.
활성 `ADMIN`과 `MASTER`만 접근할 수 있다. 비로그인은 401, 일반 회원과 차단된 계정은 403이다.

| 쿼리 | 기본값 | 동작 |
| --- | --- | --- |
| `role` | `ALL` | `ADMIN`은 운영진과 마스터, `MEMBER`는 일반 회원을 조회한다. |
| `keyword` | 빈 문자열 | 앞뒤 공백 제거 후 이름 또는 이메일에서 대소문자를 구분하지 않고 부분 검색한다. 최대 320자이며 `%`, `_`도 문자로 취급한다. |
| `page` | `0` | 0부터 시작한다. 가입일이 최신인 순서이며 동률이면 회원 ID가 큰 순서다. |
| `size` | `20` | 1~100명. `page × size`는 2,147,483,647 이하여야 한다. |

예를 들어 `GET /api/admin/members?role=ADMIN&keyword=team&page=0&size=20`은 이름 또는 이메일에 `team`이 있는 운영진과 마스터를 조회한다.

- `data.summary`의 `totalCount`, `adminCount`, `memberCount`는 차단 계정도 포함한 전체 회원 기준이며 검색 결과와 독립적이다.
- `data.content`의 각 항목은 `memberId`(문자열), `displayName`(없으면 null), `email`, `createdAt`(UTC), `role`(실제 권한), `roleVersion`(권한 버전)을 제공한다.
- `data.totalElements`, `data.totalPages`는 필터와 검색을 적용한 수치다. 결과가 없거나 마지막 페이지를 넘으면 200과 빈 목록을 반환한다.
- 잘못된 필터·검색 길이·페이지 입력은 400(`COMMON-001`)이다. 조회는 권한이나 권한 이력을 변경하지 않는다.

### 회원 권한 변경

활성 `ADMIN`과 `MASTER`가 다른 회원의 `MEMBER` ↔ `ADMIN` 전환을 요청한다. 본인과 마스터의 권한은 잠근다.

1. 목록에서 변경할 회원의 `memberId`, `role`, `roleVersion`을 확인한다. 로그인 시 갱신되는 내 정보의 `version`은 사용하지 않는다.
2. 변경을 확정한 경우에만 `PATCH /api/admin/members/{memberId}/role`을 호출한다. 목록과 같은 인증 수단에 `Content-Type: application/json`, `X-CSRF-TOKEN`을 추가한다. JWT에서도 CSRF 쿠키 전송을 위해 `credentials: 'include'`가 필요하다. 취소 시 요청하지 않는다.
3. 성공하면 목록과 집계를 다시 조회한다. 변경된 권한은 커밋 이후 다음 요청부터 적용된다. 강등된 회원은 기존 로그인으로 일반 회원 기능을 계속 사용할 수 있다.

예를 들어 권한 버전이 0인 일반 회원을 운영진으로 변경하는 요청 본문은 다음과 같다.

```json
{"role":"ADMIN","expectedRoleVersion":0}
```

성공 시 HTTP 200의 `data` 예시이다.

```json
{"memberId":"42","previousRole":"MEMBER","role":"ADMIN","roleVersion":1,"changed":true}
```

버전이 일치하고 현재 권한과 요청 권한이 같으면 `changed=false`이며 변경 이력과 버전은 그대로 유지된다. 실제 변경 시 요청자와 대상 회원을 ID 오름차순으로 잠그고 요청자의 권한을 재확인한다. 대상의 권한 갱신과 이력 저장은 같은 MySQL 트랜잭션에서 처리한다.

| HTTP | 코드 | 처리 |
| --- | --- | --- |
| 400 | `COMMON-001` | 양수 회원 ID, `MEMBER` 또는 `ADMIN`, 0 이상의 정수 버전을 확인한다. |
| 401 | 인증 오류 | 로그인과 Access 만료 여부를 확인한다. |
| 403 | `AUTH-005` | CSRF 조회 후 헤더와 쿠키를 확인한다. 인증보다 먼저 거부될 수 있다. |
| 403 | `AUTH-002`, `AUTH-004` | 운영진 권한 또는 계정 상태를 확인하고 관리자 요청을 중단한다. |
| 403 | `MEMBER-002`, `MEMBER-003` | 각각 본인, 마스터는 변경할 수 없다. |
| 404 | `MEMBER-001` | 대상이 존재하지 않는다. 목록을 다시 조회한다. |
| 409 | `MEMBER-004` | 권한이 이미 변경됐다. 목록을 다시 조회하고 사용자에게 재확인한다. 자동으로 덮어쓰지 않는다. |
| 409 | `MEMBER-005` | 차단된 회원은 승격할 수 없다. 기존 운영진 권한 회수는 가능하다. |

응답 유실 시에도 목록에서 최신 권한과 버전을 확인한다. 동일 요청을 다시 보내면 기존 변경이 반영된 경우 `MEMBER-004`가 발생한다.

### 회원 권한 변경 이력

Swagger **관리자 · 회원** 그룹에서 `GET /api/admin/members/role-histories`를 실행한다. 활성 `ADMIN`과 `MASTER`만 조회할 수 있다. JWT 모드에서는 Bearer Access Token, 세션 모드에서는 로그인 쿠키를 사용한다. 본문과 CSRF 헤더는 필요하지 않다.

| 쿼리 | 기본값 | 의미 |
| --- | --- | --- |
| `targetMemberId` | 전체 | 권한이 바뀐 회원 ID. 회원 목록의 `memberId`를 그대로 전달한다. |
| `actorMemberId` | 전체 | 권한을 변경한 회원 ID. 지정하면 시스템 이력은 제외된다. |
| `changeType` | 전체 | `INITIAL_MASTER` 최초 마스터 지정, `GRANT_ADMIN` 운영진 부여, `REVOKE_ADMIN` 운영진 회수 |
| `page` | 0 | 0부터 시작하는 페이지 번호 |
| `size` | 20 | 페이지당 1~100건. `page × size`는 2,147,483,647 이하이다. |

필터는 모두 AND 조건으로 결합한다. 예를 들어 `GET /api/admin/members/role-histories?targetMemberId=42&changeType=GRANT_ADMIN&size=10`은 회원 42의 최근 운영진 승격 이력을 최대 10건 반환한다.

- `data.content`는 변경 시각(`createdAt`, UTC) 내림차순이며 같은 시각이면 `historyId` 내림차순이다. `page`, `size`, `totalElements`, `totalPages`는 해당 조건의 페이지 정보이다. 새 변경이 발생하면 페이지 경계가 이동할 수 있으므로 최신 결과는 첫 페이지부터 다시 조회한다.
- `historyId`, `targetMemberId`, `actorMemberId`는 문자열 ID이다. `actorType=SYSTEM`인 최초 지정은 `actorMemberId`와 `actorDisplayName`이 null이다. 운영진과 마스터의 수동 변경은 모두 `actorType=MEMBER`이다.
- `previousRole`, `newRole`, `changeType`, `roleVersion`은 해당 변경 당시의 값이다. `targetDisplayName`과 `actorDisplayName`은 현재 표시 이름이며 null일 수 있다. 이름이 바뀌어도 ID로 구분한다. 이메일과 Google 식별자는 반환하지 않는다.
- 일치하는 이력이 없거나 마지막 페이지를 넘으면 200과 빈 배열을 반환한다. 잘못된 ID, 유형 또는 페이지는 400(`COMMON-001`), 인증 실패는 401, 일반·차단 회원은 403이다. 조회 조건의 회원 ID로 조회자의 권한이 바뀌지 않는다.

### Google 로그인 후 복귀 환경 선택

로그인 버튼은 API의 `GET /oauth2/authorization/google`로 브라우저 전체를 이동시킨다. `client`는 서버에 설정한 프론트를 선택한다. Google에 등록하는 주소는 두 환경 모두 API의 `/login/oauth2/code/google`이다. 프론트 주소를 Google에 추가할 필요가 없다.

| 시작 쿼리 예시 | 사용 조건 | 성공 시 복귀 예시 |
| --- | --- | --- |
| `?returnTo=/mypage` 또는 `?client=web&returnTo=/mypage` | 모든 모드 | `FRONTEND_BASE_URL`의 `/mypage` |
| `?client=local&returnTo=/mypage` | JWT 모드에서 위 로컬 HTTPS 출처가 설정된 경우 | `https://local-recruit.cotato.kr:3000/mypage` |

- `returnTo`의 기본값은 `/`이다. `/`, `/recruitments`, `/mypage`, `/admin`과 해당 하위 경로를 사용한다. 쿼리를 포함할 때는 경로 전체를 하나의 파라미터로 인코딩한다.
- 빈 `client`, 허용되지 않은 환경, 중복된 `client` 또는 `returnTo`, 외부 URL은 Google 이동 전에 HTTP 400(`COMMON-001`)으로 거부한다.
- 서버는 검증한 환경과 경로를 OAuth 요청에 저장한다. 콜백의 `client`와 `returnTo`는 무시한다. 같은 세션에서는 마지막 요청 1개만 5분 동안 유효하다.
- 취소·인증 검증 실패·저장소 장애 시 선택한 프론트의 `/login?authError=코드`로 이동한다. 요청이 없거나 만료·재사용됐거나 `state`가 다르면 기본 프론트의 `/login?authError=OAUTH-002`로 이동한다. 로그인 도중 로컬 설정이 비활성화된 경우도 같다.

### 오류 처리

| 오류 | 대응 |
| --- | --- |
| AUTH-006 | Access 만료. 탭 간에도 한 번만 재발급하고 대기한 API 요청에 새 Access를 공유한다. |
| AUTH-005 | CSRF 불일치. CSRF를 다시 조회한다. 거부된 요청은 토큰 교체 전에 중단된다. |
| AUTH-001, AUTH-007, AUTH-008, AUTH-009, AUTH-010 | 자동 재발급을 반복하지 않는다. 저장한 인증 상태를 지우고 로그인을 다시 시작한다. |
| AUTH-004 | 계정 차단을 안내한다. |
| AUTH-011 | Redis 장애. 콜백은 로그인 오류 화면으로 이동하며 API는 503을 반환한다. 교체 결과를 알 수 없으면 같은 Refresh를 자동 재전송하지 않는다. |

동일 Refresh가 두 번 사용되면 먼저 발급받은 Access도 폐기된다. 자세한 정책은 [토큰 교체와 복구](token-rotation.md)를 참고한다.
Google 회원 갱신과 Redis 생성은 별도 작업이다. Redis 장애로 로그인이 실패해도 회원 행은 남을 수 있다.

## 기본 세션 모드의 처리 경로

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
OpenAPI JSON은 같은 서버의 `/v3/api-docs`(전체), `/v3/api-docs/auth`(인증), `/v3/api-docs/members`(회원), `/v3/api-docs/admin-members`(관리자 · 회원)에 제공한다.

| 구분 | 로컬 | 배포 후 |
| --- | --- | --- |
| Swagger UI | [로컬 문서](http://localhost:8080/swagger-ui/index.html) | [배포 문서](https://recruit-api.cotato.kr/swagger-ui/index.html) |
| FRONTEND_BASE_URL | `http://localhost:3000` | `https://recruit.cotato.kr` |
| GOOGLE_REDIRECT_URI | `http://localhost:8080/login/oauth2/code/google` | `https://recruit-api.cotato.kr/login/oauth2/code/google` |

서버의 `.env`에는 해당 환경의 웹 클라이언트 ID·Secret과 위 두 URL을 함께 설정한다.
배포 스크립트가 읽는 서버의 `docker-compose.prod.yml`에도 네 환경변수를 전달하는 설정이 있어야 한다.
로컬용과 운영용 클라이언트를 구분하며, 프론트엔드와 공유하는 것은 Swagger 주소와 API 주소다.

기본 세션 모드에서는 다음 순서로 확인한다.

1. 인증 문서의 **Google 로그인 시작** 링크를 새 탭에서 연다. 이 경로와 Google 콜백은 페이지 이동 전용이다.
2. 같은 브라우저의 회원 문서에서 `GET /api/auth/me`를 실행한다. 세션 쿠키는 브라우저가 자동으로 전송한다.
3. 인증 문서에서 `GET /api/auth/csrf`를 실행한 뒤 `data.token`을 로그아웃 요청의 `X-CSRF-TOKEN` 헤더에 넣는다.
4. `POST /api/auth/logout` 성공 후 회원 정보가 401로 바뀌는지 확인한다.

기본 세션 모드에서는 `client`를 생략하거나 `web`을 사용한다. 복귀할 출처는 `FRONTEND_BASE_URL` 한 곳이다. 기본 세션 모드의 CORS는 이 출처와 팀의 로컬·운영 프론트 주소를 허용한다.
브라우저의 SameSite=Lax 정책은 CORS와 별도다. 세션을 확인할 때는 로컬끼리 또는 같은 사이트의 HTTPS 도메인끼리 연결한다.

## 기본 세션 모드의 프론트엔드 연동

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

## 기본 세션 모드의 실패와 재시도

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
HTTP 테스트는 루프백 대체 OIDC 서버와 테스트용 키를 사용한다. Spring Security의 실제 code 교환·PKCE·서명·issuer·audience·nonce·만료 검증과 JDBC 세션 경로를 실행한다. JWT 모드에서는 Redis 8.2를 추가로 사용해 교체·재사용·로그아웃·장애 복구와 Swagger 계약을 확인한다.
테스트 서버가 `role=MASTER` claim을 제공해도 신규 서비스 회원은 MEMBER로 생성되는지 확인한다.

실제 Google 동의 화면, 실제 클라이언트 자격 증명, 운영 HTTPS·프록시·브라우저 쿠키 동작은 자동 테스트의 검증 범위가 아니다.
수동 확인 시 실제 환경 값을 준비한 뒤 브라우저에서 로그인 시작·복귀·새 CSRF·내 정보·로그아웃 순서로 확인한다.
