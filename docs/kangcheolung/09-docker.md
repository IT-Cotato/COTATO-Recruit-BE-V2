# Dockerfile 과 운영용 compose (이슈 #9 · PR #10)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-12-20, `develop` |
| 브랜치 | `chore/9-docker` |
| 커밋 | `94c6d2c` Dockerfile·`.dockerignore`, `7356994` compose |
| 변경 | 3개 파일, +109 |

## 배경

서버에 배포하려면 "어디서 실행해도 같은" 실행 단위가 필요했다. 인프라 계획 1단계(컨테이너화)다.
운영 DB 는 Cloud SQL 을 쓰기로 해서, compose 는 앱만 기본으로 띄운다.

## 구현 내용

### `Dockerfile` (두 단계 빌드)

```text
1단계 (eclipse-temurin:17-jdk)
  빌드 설정 복사 → 의존성 내려받기 → 소스 복사 → ./gradlew bootJar -x test
2단계 (eclipse-temurin:17-jre)
  jar 하나만 복사 → app 사용자로 실행
```

| 설정 | 이유 |
|---|---|
| 빌드 설정을 소스보다 먼저 복사 | 소스만 바뀌면 의존성 레이어를 재사용해 빌드가 빨라진다 |
| `*-plain.jar` 제외 | 실행할 수 없는 jar 라서 실행 jar 하나만 고른다 |
| 실행 단계는 JRE | 이미지가 작아진다 |
| root 가 아닌 `app` 사용자 | 컨테이너가 뚫려도 권한이 제한된다 |
| `TZ=Asia/Seoul` | 서버 위치와 상관없이 `timestamp` 가 한국 시간 |
| `-XX:MaxRAMPercentage=75` | 작은 서버에서 메모리 한도 안에서 힙을 쓴다 |
| `bootJar -x test` | 테스트는 DB 가 필요해 이미지 빌드에서 빼고 CI 에서 돌린다 |

### `.dockerignore`

`.env`, `.env.*`(`.env.example` 제외), `build/`, `.gradle/`, `.git/`, `.idea/`, `.claude/`, `CLAUDE.md`, compose 와 Dockerfile 을 뺀다.
실행 이미지에는 jar 하나만 복사하므로 `.env` 가 들어갈 경로가 없다.

### `docker-compose.prod.yml` (당시)

| 서비스 | 내용 |
|---|---|
| `app` | `prod` 프로필, `127.0.0.1:8080` 에만 연다, `/actuator/health` 헬스체크, `restart: unless-stopped` |
| DB | `profiles: ["db"]` 라서 `--profile db` 를 붙일 때만 뜬다. 포트를 밖에 열지 않는다 |

접속 정보는 `PROD_DB_*` 가 있으면 그 DB 에, 없으면 같은 compose 의 DB 컨테이너에 붙는다.

```bash
# 시험 서버 (DB 컨테이너 포함)
docker compose -f docker-compose.prod.yml --profile db up -d --build
```

> **지금의 compose 에서는** 이 명령이 `nginx` 도 함께 띄운다(#21, #24). 인증서가 없는 서버에서는 Nginx 가 뜨지 않는다.
> 앱과 DB 만 시험하려면 명령 끝에 `app mysql` 을 붙인다. 앱에는 Google 로그인 변수도 필요하다(#25).

## API 변경

없음.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| 앱만 기본, DB 는 선택 | 운영 DB 는 Cloud SQL | 처음 안: 앱과 DB 를 항상 같이 |
| DB 컨테이너를 남김 | 부하테스트·장애 시험용 서버에 쓴다 | 삭제 |
| 8080 을 `127.0.0.1` 에만 | 밖에서는 앞단 프록시만 거치게 한다 | 전체 공개 |

## 검증

| 확인 | 결과 |
|---|---|
| `./gradlew cleanTest build` | 성공 |
| compose 문법 | 프로필 유무 두 경우 통과 |
| `--profile db` | 앱·DB healthy, health 200 |
| `PROD_DB_*` 로 외부 DB | 앱 healthy, health 200 |
| 이미지 | `/app` 에 jar 하나, 실행 사용자 `app`, 한국 시간 |

## 당시 확인하지 못했던 것

- ~~x86 서버에서의 동작 (확인은 arm64 노트북)~~ 해결됨 (CD 가 `linux/amd64` 로 빌드하고 서버에서 동작)
- ~~재부팅 뒤 자동 실행~~ 해결됨 ([18-cd-deploy.md](18-cd-deploy.md) 에서 확인)
- 메모리 한도에서 `MaxRAMPercentage` 의 효과는 아직 확인하지 않았다.

## 이후 변경

- DB 컨테이너가 PostgreSQL → MySQL 8.4 (#12)
- 저장소 이미지를 받을 수 있게 `image: ${APP_IMAGE:-recruit-app:local}` 추가 (#19)
- `nginx`, `certbot` 서비스 추가 (#21, #24)
- Google 로그인 환경변수 4개 추가 (#25)

closes #9
