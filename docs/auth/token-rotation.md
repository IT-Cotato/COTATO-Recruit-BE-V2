# Redis 로그인 상태와 Refresh Token Rotation

`TokenService`는 로그인마다 고유한 `sid`를 부여한다. 한 계정의 여러 기기에서 독립적으로 로그인할 수 있다.
[JWT 키](jwt.md)와 [Redis](redis.md)를 준비하고 `SPRING_PROFILES_ACTIVE=local,jwt,redis`로 실행하면 서비스가 등록된다.
[Google 콜백과 HTTP API](google-login.md#jwt-인증-연동)도 두 프로필이 함께 활성화되면 이 서비스를 사용한다. OAuth 요청 정보만 임시 세션에 저장하고 서비스 로그인은 Redis에서 관리한다.

## 호출 계약

| 호출 | 동작 |
| --- | --- |
| `startLogin(memberId)` | Google 인증이 끝난 회원의 활성 상태를 확인한다. 새 UUID와 1세대 Refresh Token을 만들고 Redis 생성에 성공하면 Refresh만 반환한다. |
| `refresh(raw)` | 서명과 용도를 확인하고 다음 세대 Refresh 후보를 만든다. 현재 회원을 확인한 후 Access도 서명한다. Redis 교체가 성공하면 두 토큰을 반환한다. |
| `authenticate(raw)` | Access를 검증하고 MySQL에서 현재 권한과 활성 상태를 읽는다. Redis에서 로그인과 회원이 일치하면 유휴 기한을 갱신하고 회원을 반환한다. |
| `logout(raw)` | 서명과 만료를 검증한 Refresh의 회원과 로그인만 삭제한다. 이미 키가 없어도 성공한다. 재발급 직전의 Refresh로도 같은 로그인을 종료할 수 있다. |

`raw`는 접두어가 없는 해당 용도의 JWT이다. 원문이나 반환 객체를 로그에 남기지 않는다.
회원 조회와 Redis 명령은 별도 작업이다. 회원 변경이 커밋된 뒤 시작하는 인증부터 최신 권한이 반영된다.
정상 교체는 기존 Access의 잔여 유효기간에 영향을 주지 않는다. 로그아웃·재사용·유휴 만료로 키가 없어지면 모든 세대의 Access가 거부된다.

## 저장 구조와 만료

- 키는 `recruit:<namespace>:auth:grant:{<sid>}`이다. 환경별 기본값은 `local`, `test`, `prod`이다. 로컬과 운영은 `AUTH_REDIS_NAMESPACE`로 변경할 수 있다.
- Hash에는 `memberId`, `generation`, `refreshTokenHash`(SHA-256, 64자리 16진수), `absoluteExpiresAt`(Unix 밀리초)만 둔다. 원문과 회원 권한은 저장하지 않는다.
- `login-grant.lua`는 생성, 정상 인증, 교체 시 Redis `TIME`과 `PEXPIREAT`으로 만료를 설정한다. 기한은 `min(현재 시각 + JWT_LOGIN_IDLE_TIMEOUT, 최초 Refresh exp)`이다.
- 기본 유휴 시간은 60분, 최초 Refresh의 유효기간은 7일, Access는 15분이다. 최초 만료 경계 근처에 발급된 Access도 Redis 키보다 오래 쓸 수 없다.

## 동시성 및 장애 대응

서명이 검증된 Refresh에 대해서만 같은 Redis 스크립트 안에서 현재 회원·세대·해시와 최초 만료 시각을 검사한다.
세대와 해시가 일치하면 다음 세대와 해시로 교체한다. 세대 또는 해시가 다르면 해당 로그인 키를 삭제한다.
같은 Refresh를 동시에 보내면 한 요청만 교체에 성공하고 다음 요청이 재사용을 감지해 방금 교체한 토큰도 쓸 수 없게 된다.
프론트 연동 시 같은 브라우저의 탭 간에도 재발급을 한 번만 실행하고, 대기 중인 요청이 결과를 공유해야 한다.

| 서비스 오류 | 대응 |
| --- | --- |
| `AUTH-006` | Access 만료. 유효한 Refresh로 한 번만 교체를 시도한다. |
| `AUTH-007` / `AUTH-008` | 잘못된 Access 또는 만료·무효 Refresh. 원문을 다시 보내지 않는다. |
| `AUTH-009` / `AUTH-010` | 재사용으로 로그인 폐기 또는 이미 종료된 로그인. 재로그인이 필요하다. |
| `AUTH-011` | 저장소 오류 또는 비정상 상태. 작업 성공을 반환하지 않는다. 저장소와 연결을 확인한다. |
| `AUTH-001` / `AUTH-004` | 회원이 없거나 차단됐다. 토큰을 갱신하지 않는다. |

Redis 응답이 유실되면 명령의 반영 여부를 확정할 수 없다. 같은 Refresh로 교체를 재시도하면 재사용으로 처리될 수 있으므로 다시 로그인한다.
로그아웃 타임아웃도 삭제가 확인된 상태로 간주하지 않는다. 유효한 Refresh를 보유하고 있으면 복구 후 로그아웃을 다시 시도할 수 있다.

## 로컬 검증

Docker가 실행 중인 환경에서 `./gradlew test --tests 'com.cotato.recruit.domain.auth.token.*'`로 통합 테스트를 수행한다.
Testcontainers의 MySQL 8.4와 Redis 8.2, 테스트 중 생성한 임시 RSA 키를 사용한다. 장애 테스트는 전용 Redis 컨테이너만 일시 정지하고 `finally`에서 재개한다.
