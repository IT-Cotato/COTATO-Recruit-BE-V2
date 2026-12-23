# 운영 JWT 전환과 복구

기본 배포는 기존 세션 인증을 유지한다. 이미지 배포와 인증 전환은 별도 작업이다. CD는 이미지를 게시하며 VM의 Compose 파일, 스크립트, 환경 파일, 서명 키를 갱신하지 않는다. 아래 명령은 운영 전환을 승인받은 시점에만 실행한다.

## 1. 전환 전 준비

- 먼저 JWT를 지원하는 앱 이미지가 세션 모드로 정상 기동 중인지 확인한다. 기존 DB와 회원·세션 테이블을 유지한다. JWT 모드에서도 Google 인증 요청을 잠시 보관하는 데 JDBC 세션을 쓴다.
- 프론트엔드가 [JWT HTTP 계약](google-login.md#프론트-및-swagger-사용-순서)을 처리할 수 있어야 한다. 기존 로그인 세션으로 Bearer 인증을 대체할 수 없다. 재로그인 안내와 세션용 프론트 버전도 준비한다.
- 단일 앱을 재생성하는 동안 일시적인 502가 발생할 수 있다. 전환 시간을 공지하고 모니터링한다. 타이머와 수동 실행은 같은 `flock` 잠금을 쓴다. 실행이 겹치면 먼저 시작한 작업이 끝난 뒤 다시 실행한다.
- VM에 Bash, OpenSSL, `flock`, `cmp`, `awk` 및 `!reset`과 `--wait`를 지원하는 Docker Compose가 필요하다. 기존 VM 설정을 백업하고 배포 서비스가 실행 중이지 않을 때 아래 파일을 같은 버전으로 설치한다. 배포 디렉터리와 스크립트는 관리자만 변경할 수 있게 한다.

| 저장소 파일 | VM 배포 디렉터리 `/opt/recruit`에 둘 파일 |
| --- | --- |
| `docker-compose.prod.yml`, `docker-compose.jwt.yml` | 두 파일을 원래 이름 그대로 배치한다. |
| `deploy/deploy.sh`, `deploy/init-jwt-keys.sh` | `deploy.sh`, `init-jwt-keys.sh`로 설치하고 실행 권한을 설정한다. |

## 2. 비밀 값과 키

기존 VM의 `.env`를 유지하고 관리자 전용 권한(0600)으로 편집한다. 로컬 개발 파일을 복사하지 않는다. 비밀번호·키·인증 헤더·쿠키와 전체 `docker compose config` 출력은 로그나 이슈에 기록하지 않는다.

| 설정 | 운영 기준 |
| --- | --- |
| `PROD_DB_URL`, `PROD_DB_USERNAME`, `PROD_DB_PASSWORD` | 기존 운영 MySQL 설정 유지 |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | 팀 운영용 OAuth 클라이언트 유지 |
| `GOOGLE_REDIRECT_URI` | `https://recruit-api.cotato.kr/login/oauth2/code/google` |
| `FRONTEND_BASE_URL` | `https://recruit.cotato.kr` |
| `REDIS_PASSWORD` | 운영 전용 무작위 값. 기존 Redis가 있다면 현재 비밀번호와 일치해야 한다. |
| `JWT_KEY_GID` | 기본 10001. 다른 용도와 겹치지 않는 그룹을 선택한다. |
| `AUTH_REDIS_NAMESPACE` | 운영 기본값 `prod`. 개발·테스트와 공유하지 않는다. |
| `JWT_ACCESS_TOKEN_TTL`, `JWT_REFRESH_TOKEN_TTL`, `JWT_LOGIN_IDLE_TIMEOUT` | 기본 `15m`, `7d`, `60m`. Access 수명은 Refresh보다 짧아야 한다. |

신규 설치에서만 아래 키 생성 명령을 한 번 실행한다. 기본 그룹을 바꾸면 `.env`와 키 생성 명령의 `JWT_KEY_GID`를 동일하게 지정한다. 생성 스크립트는 `.env`를 읽지 않는다.

```sh
cd /opt/recruit
sudo ./init-jwt-keys.sh
sudo ./deploy.sh check-jwt
```

- 기존 `jwt-keys` 디렉터리가 있으면 생성이 중단된다. 생성 도중 실패해도 기존 키를 지우지 말고 보호된 백업과 상태를 먼저 확인한다. 키는 관리자만 접근할 수 있는 별도 장소에 백업한다.
- Access·Refresh용 RSA 3072비트 키 두 쌍을 만든다. 디렉터리는 0700, 파일은 0440이다. 비루트 앱은 보조 그룹으로 읽기 전용 파일 4개만 마운트한다. 컨테이너 경로와 `prod,jwt,redis`는 Compose가 지정한다. 로컬 PEM 경로나 프로필을 직접 설정할 필요가 없다.
- `check-jwt`는 현재 앱 이미지에 로컬 태그를 붙인다. 키 쌍·형식·권한, Google 설정과 DB 비밀번호 유무, 콜백 경로와 HTTPS 사용을 점검한다. Redis가 없으면 시작하고 새 설정으로 인증 PING을 보낸다. 앱 교체나 인증 방식 저장은 없다. Redis를 재생성하지 않으므로 비밀번호 변경은 별도 작업이다. 이 단계는 Spring 설정 전체나 실제 Google 로그인을 검증하지 않는다.

## 3. 전환과 확인

```sh
cd /opt/recruit
sudo ./deploy.sh jwt
sudo cat auth-mode
curl -fsS https://recruit-api.cotato.kr/actuator/health
```

현재 이미지로 사전 점검을 다시 수행하고 앱만 교체한다. 기본 대기 한도는 180초이다. 앱 헬스체크와 `/api/auth/csrf`의 JWT 전용 쿠키 발급을 확인한 뒤 `auth-mode`를 `jwt`로 원자적으로 교체한다. 타이머가 새 이미지를 배포할 때도 이 방식을 사용한다. 이후 기본 Compose 파일만으로 앱을 직접 재생성하면 선택한 모드가 반영되지 않는다.

Redis에는 `--no-recreate`, 앱에는 `--no-deps --force-recreate`를 적용한다. [Docker Compose의 up 옵션](https://docs.docker.com/reference/cli/docker/compose/up/)을 서비스별로 나눠 사용하는 이유는 앱 배포 중 비영속 Redis에 저장한 로그인 상태를 유지하기 위해서다.

1. 상태 응답이 `UP`이고 Swagger 인증 그룹에 `POST /api/auth/refresh`, 회원 그룹에 `bearerAuth`가 있는지 확인한다.
2. 승인된 테스트 계정으로 Google 로그인 후 프론트 복귀와 `__Host-RECRUIT_REFRESH` 쿠키를 확인한다. 콜백 URL에 서비스 토큰이 없어야 한다.
3. 프론트에서 쿠키를 포함해 CSRF를 받고 재발급한다. Access를 메모리에 두고 Bearer로 내 정보를 조회한다. 동시에 여러 탭에서 같은 Refresh를 쓰지 않도록 재발급을 직렬화한다.
4. 로그아웃 후 이전 Access로 내 정보 조회가 401인지 확인한다. 실계정으로 실행하면 운영 회원이 생성될 수 있다.

## 4. 실패와 복구

- 사전 점검 실패 시 기존 앱을 유지한다. 키 파일, 그룹, Redis 상태와 비밀번호 일치 여부를 확인한다.
- 전환 중 새 앱이 기동하지 못하면 같은 이미지의 직전 모드로 복구를 시도하고 명령은 실패로 종료한다. 공통 환경 파일·키·DB 변경은 복구 대상에 포함되지 않는다. 복구도 실패하면 백업과 의존 서비스를 확인한다.
- 새 이미지 자동 배포가 실패하면 직전 정상 이미지로 같은 인증 방식을 복구한다. 실패한 이미지 재시도 정책은 기존 배포 절차를 따른다.
- 프론트 호환성 문제나 Redis 장애로 수동 복귀할 때는 세션용 프론트와 함께 아래 명령을 적용한다. `auth-mode`가 `session`이고 회원 Swagger가 `sessionCookie`인지 확인한다.

```sh
cd /opt/recruit
sudo ./deploy.sh session
sudo cat auth-mode
```

모드 전환은 기존 세션이나 Redis 로그인을 일괄 폐기하지 않는다. 같은 키·네임스페이스로 재전환하면 아직 유효한 JWT가 다시 허용될 수 있다. 전체 로그아웃이 필요하면 별도 폐기 계획을 세운다. [비영속 Redis](redis.md)를 재생성하면 기존 JWT 로그인이 사라진다.

## 로컬 재현

Docker와 위 도구가 설치된 격리 개발 환경에서 실행한다. 임시 MySQL·Redis와 임의의 OAuth 설정으로 키 누락, 세션 → JWT 전환, 동일 이미지 타이머 호출, 세션 복귀와 Redis 컨테이너 유지를 검사한다. 실제 Google이나 운영 DB에 접속하지 않는다.

```sh
docker build -t recruit-jwt-check:local .
bash deploy/tests/jwt-switch.sh recruit-jwt-check:local
```
