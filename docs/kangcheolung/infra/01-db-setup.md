# DB 연동과 환경 설정 (이슈 #1 · PR #2)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-11-23, `develop` |
| 브랜치 | `feat/1-db-setup` |
| 커밋 | `674fa24` 로컬 PostgreSQL compose, `993260d` 프로필·DB 설정, `f91c8ca` `.env.example` |
| 변경 | 6개 파일, +34 |

> 이 문서의 DB 는 당시의 PostgreSQL 이다. 지금은 MySQL 을 쓴다. → [11-mysql.md](11-mysql.md)

## 배경

프로젝트를 막 만든 상태라 DataSource 설정이 없었고, 그래서 `./gradlew test` 의 `contextLoads` 가 실패했다.
애플리케이션이 DB 에 연결되게 하고, 비밀 값은 코드 밖(`.env`)에 두고, 로컬과 운영 설정을 나눌 자리를 만드는 것이 목적이었다.

## 구현 내용

### 설정 파일 구성

```text
application.yml         공통: .env 읽기, 기본 프로필
application-local.yml   로컬: DB 접속, JPA
application-prod.yml    운영: 이 시점에는 빈 파일 (#4 에서 채움)
.env.example            변수 이름만. 실제 값은 .env (git 에 올리지 않음)
db/migration/.gitkeep   Flyway 마이그레이션 위치
```

### `application.yml`

```yaml
spring:
  config:
    import: optional:file:.env[.properties]
  application:
    name: recruit
  profiles:
    active: ${SPRING_PROFILES_ACTIVE:local}
```

- `optional:` 이라서 `.env` 가 없어도 오류 없이 넘어간다. CI 나 서버처럼 환경변수로 값을 주는 곳에서 쓸 수 있다.
- `[.properties]` 는 확장자가 없는 `.env` 를 properties 형식으로 읽으라는 표시다.

### `application-local.yml`

- 접속 주소, 계정, 비밀번호를 모두 `DB_*` 환경변수로 받는다.
- `ddl-auto: validate` — Hibernate 는 테이블을 만들거나 고치지 않고 확인만 한다. 스키마는 Flyway 로만 바꾼다.
- `open-in-view: false` — 요청이 끝날 때까지 DB 연결을 붙잡지 않는다.

### 로컬 DB (`docker-compose.yml`, 지금은 삭제됨)

`postgres:17` 컨테이너를 띄우고 데이터는 `recruit-postgres-data` 볼륨에 보존했다. 호스트 포트는 `${DB_PORT:-5432}`.

## API 변경

없음.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| `DB_URL` 하나 대신 `DB_PORT`, `DB_NAME` 으로 나눔 | 접속 주소의 포트와 compose 의 포트가 어긋나는 실수를 막는다. 값을 `.env` 한 곳에서만 쓴다 | `DB_URL` 하나로 받기 |
| `ddl-auto: validate` | Flyway 를 쓰므로 스키마 변경 경로를 하나로 유지한다 | `update` |
| 프로필 파일 분리 | 로컬 값과 운영 값이 섞이지 않게 한다 | 파일 하나에 모두 |

## 검증

| 확인 | 결과 |
|---|---|
| `docker compose up -d` | 컨테이너 기동, `pg_isready` 통과 |
| `./gradlew test` | 1개 통과 (이전에는 실패) |
| `./gradlew build` | 성공 |
| 테스트 로그 | `local` 프로필, PostgreSQL 17.12 연결, Flyway 가 `flyway_schema_history` 생성 |
| DBeaver | 같은 접속 정보로 연결 확인 |

`./gradlew bootRun` 은 이 PR 에서 실행하지 않았다.

## 이후 변경

- ~~`application-prod.yml` 설정~~ 해결됨 (#4 에서 DB 설정 추가)
- ~~Swagger, 공통 응답, CORS, Security, BaseEntity~~ 해결됨 (#4)
- ~~로컬용 compose~~ 삭제됨 (#12, 각자 설치한 MySQL 사용)
- ~~첫 마이그레이션~~ 해결됨 (팀원의 #25 에서 추가)

closes #1
