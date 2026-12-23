# PostgreSQL → MySQL 전환 (이슈 #11 · PR #12)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-12-21, `develop` |
| 브랜치 | `chore/11-mysql` |
| 커밋 | `247be4f` 드라이버·Flyway, `e1d66d6` compose·환경 예시 |
| 변경 | 6개 파일, +21 / -33 |

## 배경

팀 회의에서 DB 를 MySQL 로 통일하기로 했다. 엔티티와 마이그레이션이 아직 없어 **옮길 데이터가 없는 지금** 바꾸는 것이 비용이 가장 작았다.

## 구현 내용

| 파일 | 전 | 후 |
|---|---|---|
| `build.gradle` | `postgresql`, `flyway-database-postgresql` | `mysql-connector-j`, `flyway-mysql` |
| `application-local.yml` | `jdbc:postgresql://…` | `jdbc:mysql://localhost:${DB_PORT}/${DB_NAME}?characterEncoding=UTF-8` |
| `application-prod.yml` | PostgreSQL 드라이버 | `com.mysql.cj.jdbc.Driver` |
| `docker-compose.prod.yml` | PostgreSQL | `mysql:8.4`, `utf8mb4`, `mysqladmin ping` 헬스체크 |
| `docker-compose.yml` | 로컬 DB 컨테이너 | **삭제** |
| `.env.example` | 변수 이름 | 로컬 DB 준비 안내 추가 |

### 로컬에서 준비하는 방법

각자 설치한 MySQL 에 DB 와 사용자를 만든다.

```sql
CREATE DATABASE recruit CHARACTER SET utf8mb4;
CREATE USER 'recruit'@'localhost' IDENTIFIED BY '<비밀번호>';
GRANT ALL PRIVILEGES ON recruit.* TO 'recruit'@'localhost';
```

그다음 `.env` 에 `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` 를 채운다. 값은 git 에 올리지 않는다.

## API 변경

없음.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| MySQL 8.4 | 팀 결정 | PostgreSQL 유지 |
| 로컬 compose 삭제 | 이전 과제처럼 각자 설치한 MySQL 을 쓰기로 함 | 컨테이너 DB 유지 |
| `utf8mb4` | 한글과 이모지를 저장한다 | 기본 문자셋 |

## 검증

| 확인 | 결과 |
|---|---|
| `./gradlew cleanTest build` | 성공, 테스트 1개 |
| 로컬 MySQL 9.3 | 기동, health 200, Flyway 검증 |
| MySQL 8.4 컨테이너 | 기동, health 200, Flyway 검증 |
| 운영 compose 두 방식 | health 200 |

## 당시 확인하지 못했던 것

- ~~Cloud SQL 이 MySQL 8.4 를 지원하는지~~ 해결됨 (`MYSQL_8_4` 인스턴스를 만들어 쓰는 중)
- ~~CI 를 MySQL 기준으로 추가~~ 해결됨 ([14-ci.md](14-ci.md))
- 한글 저장·조회는 이 PR 에서 확인하지 못했다.

closes #11
