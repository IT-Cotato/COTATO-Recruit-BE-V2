# 인증용 Redis 실행 가이드

기본 모드의 [Google 로그인](google-login.md)과 로그아웃은 MySQL의 Spring Session JDBC를 사용한다.
`redis`와 `jwt` 프로필을 함께 켜면 [토큰 관리 서비스](token-rotation.md)가 Redis에 로그인 상태를 저장하며 [JWT HTTP 계약](google-login.md#jwt-인증-연동)이 적용된다. 기존 회원·세션 테이블은 그대로 사용한다.

## 활성화 방식

| 환경 | Redis 컨테이너 | Spring 프로필 | 앱 상태 점검 |
| --- | --- | --- | --- |
| 기존 환경 | 필요 없음 | `local` 또는 `prod` | Redis 연결을 생성하거나 점검하지 않는다. |
| 로컬 개발 | 로컬 Compose | `local,redis` | Redis 연결을 포함한다. |
| 로컬 JWT 인증 | 로컬 Compose | `local,jwt,redis` | Redis 연결과 [서명 키](jwt.md)가 필요하다. |
| 운영 연결 점검 | 운영 Compose의 `redis` 서비스 | `prod,redis` | Redis 연결을 포함한다. |
| 운영 JWT 인증 | 운영 Compose + JWT 재정의 파일 | `prod,jwt,redis` | Redis와 서명 키를 검사하고 JWT 쿠키 발급을 확인한다. |

Compose 프로필은 실행할 컨테이너를 선택하고 Spring 프로필은 앱의 Redis 연결을 켠다.
앱이 `redis` 프로필을 사용하면 연결·명령 제한 시간은 각각 2초이며 Redis 장애가
`/actuator/health`와 자동 배포의 성공 판정에 영향을 준다.

## 로컬 실행

1. 기존 MySQL·Google 설정을 유지하고 프로젝트 루트의 `.env`에 `.env.example`의 Redis 항목을 추가한다.
   `REDIS_PASSWORD`에는 개발 전용으로 생성한 충분히 긴 무작위 값을 넣는다. 빈 값으로는 Redis가 시작되지 않는다.
2. Docker Compose에서 `!reset`을 지원하는 버전을 사용한다. 아래 명령은 로컬 Redis만 시작한다.

```sh
docker compose -f docker-compose.local.yml config --quiet
docker compose -f docker-compose.local.yml up -d --wait
docker compose -f docker-compose.local.yml ps
SPRING_PROFILES_ACTIVE=local,redis ./gradlew bootRun
```

기본 접속 주소는 `localhost:6379`이고 계정은 `default`이다. 다른 Redis가 6379를 쓰고 있으면
`.env`에서 `REDIS_PORT`만 변경한다. 로컬 Compose와 앱이 같은 값을 읽는다.
다른 터미널에서 `curl -fsS http://localhost:8080/actuator/health`로 `UP`을 확인한다.
앱을 종료한 뒤 아래 명령으로 로컬 Redis를 정리한다.

```sh
docker compose -f docker-compose.local.yml down -v
```

통합 테스트는 Docker가 실행 중이면 `./gradlew test`로 수행한다.
Testcontainers가 독립된 MySQL과 Redis를 만들고 임시 인증값을 사용하므로 개발용 Redis를 켤 필요가 없다.

## 운영 적용 순서

운영 JWT 활성화와 복귀에는 [전환 전용 절차](production-jwt.md)를 사용한다. 아래 순서는 전환 전에 세션 인증을 유지하며 Redis 연결만 점검할 때 사용한다.

1. VM의 Compose 파일을 저장소 버전과 대조하고 백업한다. 자동 배포는 앱 이미지를 교체하며 Compose 파일과 환경변수는 별도로 반영해야 한다.
2. 운영용 `REDIS_PASSWORD`를 서버 환경 파일에 등록한다. 앱의 `SPRING_PROFILES_INCLUDE`는 아직 비워 둔다.
   환경 파일 접근 권한을 제한하고 비밀번호가 출력되는 전체 `docker compose config` 결과를 공유하지 않는다.
3. 기존 앱과 같은 Compose 프로젝트에서 아래 명령을 실행한다. 앱이나 DB를 재시작하지 않고 Redis 상태를 먼저 확인한다.

```sh
docker compose -f docker-compose.prod.yml --profile redis config --quiet
docker compose -f docker-compose.prod.yml --profile redis up -d --wait redis
docker compose -f docker-compose.prod.yml --profile redis ps redis
```

4. Redis가 `healthy`가 된 뒤 앱에서 연결을 사용할 시점에만 `SPRING_PROFILES_INCLUDE=redis`를 추가한다.
   기존 `prod` 프로필은 유지한다. 앱은 내부 주소 `redis:6379`에 연결하며 호스트에 Redis 포트를 공개하지 않는다.
5. 다음 앱 배포 또는 계획된 앱 컨테이너 재생성 후 `/actuator/health`가 `UP`인지 확인한다.
   배포 스크립트는 이미지가 동일하면 종료하므로 환경 파일 편집만으로 실행 중인 앱의 설정이 바뀌지 않는다.

## 장애와 복구

- 컨테이너 메모리 한도는 128 MiB, Redis의 `maxmemory`는 64 MiB이다. 초기값이므로 운영 VM의 가용 메모리를 확인한다.
  `noeviction`은 메모리가 부족할 때 기존 키를 임의로 지우지 않으며 메모리를 늘리는 쓰기가 실패할 수 있다.
- 자동 RDB 저장과 AOF를 끈다. 재시작으로 로그인 키가 사라지면 해당 JWT로 인증·재발급할 수 없어 다시 로그인해야 한다. 기존 JDBC 세션은 이 저장소를 사용하지 않는다.
- 연결 장애 시 컨테이너 상태, 앱과 Redis가 사용하는 비밀번호, Compose 네트워크, 메모리 사용량을 확인한다.
  Redis가 활성화된 상태에서 연결이 끊기면 `/actuator/health`는 HTTP 503과 `DOWN`을 반환한다.
  연결 복구 후 앱 재시작 없이 HTTP 200과 `UP`으로 돌아오는지 확인한다.
- 현재 JDBC 세션 단계에서는 앱의 `SPRING_PROFILES_INCLUDE`에서 `redis`를 제거하고 앱을 재생성하면 이전 구성으로 복귀할 수 있다.
  JWT 전환 이후에는 `deploy.sh session`으로 명시적으로 복귀한다.
