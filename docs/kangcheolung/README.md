# 코테이토 리크루트 백엔드: 작업 기록 (kangcheolung)

코테이토 동아리 모집 사이트의 백엔드에서 내가 맡은 **ADMIN(모집 준비)** 과 **인프라** 를 정리한 문서다.

## 지금 상태 (2026-12-31)

| 구분 | 끝난 것 | 다음 |
|---|---|---|
| ADMIN | 모집 공고 등록·조회·수정·삭제·마감 | 파일 업로드 → 지원서 양식 → 회원 기수 |
| 인프라 | CI, 자동 배포, HTTPS, Cloud SQL | 모니터링·알림 → 백업·복구 → 무중단 → 부하테스트 |

## 담당 기능

| 영역 | 기능 | 상태 | 문서 |
|---|---|---|---|
| ADMIN | 모집 공고 관리 (5.2.1) | ✅ | [60](backend/60-recruitment-create.md), [62](backend/62-recruitment-query.md), [64](backend/64-recruitment-manage.md) |
| ADMIN | 파일 업로드 (공통) | ⬜ | [계획](admin/plan.md#4-파일-업로드) |
| ADMIN | 지원서 양식 (5.2.2) | ⬜ | [계획](admin/plan.md#5-지원서-양식) |
| ADMIN | 회원 권한 남은 부분 (5.6) | ⬜ | [계획](admin/plan.md#6-회원-기수와-권한) |
| 인프라 | 컨테이너, CI/CD, 서버, HTTPS | ✅ | [구조](infra/architecture.md) |
| 인프라 | 모니터링, 백업·복구, 무중단, 부하테스트, 비용 | ⬜ | [계획](infra/plan.md) |

## 나중에 작업할 때 챙길 것

- **파일 업로드**: 앱과 Nginx의 업로드 제한이 둘 다 1MB라 함께 올려야 한다. ([계획](admin/plan.md#4-파일-업로드))
- **부하테스트**: 지원서 저장·제출·업로드 API, 시험용 로그인(운영에서는 꺼짐), 시험 계정이 먼저 있어야 한다. ([계획](infra/plan.md#6-부하테스트))

## 구조

```text
사용자 → https://recruit-api.cotato.kr → Nginx → Spring Boot → Cloud SQL (MySQL 8.4)
개발자 → PR → CI → develop 머지 → 이미지 → 서버가 1분마다 확인해 교체
```

자세한 내용은 [인프라 구조](infra/architecture.md), [ADMIN 구조](admin/architecture.md)에 있다.

## 기술 스택

| 구분 | 사용 |
|---|---|
| Backend | Java 17, Spring Boot 4.1.1, Spring Security, Data JPA |
| DB | MySQL 8.4, Flyway |
| 인증 | Google OIDC, JDBC 세션 (선택: JWT + Redis) |
| 문서 | springdoc(Swagger) 3.1.1 |
| 테스트 | JUnit, Testcontainers |
| 인프라 | Docker Compose, Nginx, GitHub Actions, GCP(Compute Engine, Cloud SQL, Artifact Registry, Cloud Storage) |

## 로컬 실행

JDK 17 과 MySQL 이 필요하다.

1. 로컬 MySQL 에 `recruit` DB 를 만든다.
2. `.env.example` 을 `.env` 로 복사하고 DB 접속 값과 Google OAuth 값을 채운다.
3. 실행한다.

```bash
./gradlew bootRun
```

Swagger: http://localhost:8080/swagger-ui/index.html

어드민 API 를 호출하려면 Google 로 로그인한 계정이 `ADMIN` 이상이어야 한다. ([최초 마스터 지정](../auth/master-bootstrap.md))

로컬에서 마스터를 지정할 때는 앱을 한 번 실행해 Google 로 로그인한 뒤, 저장소 최상위 폴더의 대화형 터미널에서 아래를 실행한다. 연결 문서의 `docker exec` 명령은 서버 컨테이너용이다. 입력할 값(회원 ID, Google sub)은 연결 문서의 절차를 따른다.

```bash
./gradlew bootJar
```

```bash
java -Duser.timezone=UTC -jar build/libs/recruit-0.0.1-SNAPSHOT.jar bootstrap-master
```

## 테스트

Docker 만 켜져 있으면 된다. 테스트는 Testcontainers 의 MySQL 과 테스트 프로필 설정을 써서 로컬 MySQL 과 `.env` 가 필요 없다.

```bash
./gradlew build
```

## 문서

### 전체 기준

| 문서 | ADMIN | 인프라 |
|---|---|---|
| 요구사항 분석 | [admin](admin/requirements.md) | [infra](infra/requirements.md) |
| 정책 | [admin](admin/policy.md) | - |
| API 목록 | [admin](admin/api.md) | - |
| 데이터 모델 | [admin](admin/domain.md) | - |
| 구조와 기술 | [admin](admin/architecture.md) | [infra](infra/architecture.md) |
| 구현 순서 | [admin](admin/plan.md) | [infra](infra/plan.md) |
| 테스트 기준 | [admin](admin/test.md) | [infra](infra/test.md) |

### 이슈별 작업 문서

PR 마다 무엇을 왜 했는지 적은 기록이다. 새 문서를 만들면 여기에 한 줄 추가한다.

#### 백엔드

| 문서 | 이슈 · PR | 내용 |
|---|---|---|
| [03-base-setup.md](backend/03-base-setup.md) | #3 · #4 | 백엔드 기본 세팅 (응답 형식, 공통 설정) |
| [07-exception-response.md](backend/07-exception-response.md) | #7 · #8 | 전역 예외 처리 응답 보강 (400, 404, 405) |
| [56-domain-entities.md](backend/56-domain-entities.md) | #56 · #57 | 도메인 엔터티와 테이블 (V5) |
| [60-recruitment-create.md](backend/60-recruitment-create.md) | #60 · #61 | 모집 공고 등록·임시저장 API |
| [62-recruitment-query.md](backend/62-recruitment-query.md) | #62 · #63 | 모집 공고 목록·상세 조회 API |
| [64-recruitment-manage.md](backend/64-recruitment-manage.md) | #64 · #65 | 모집 공고 수정·삭제·조기 마감·다시 모집 API |

#### 인프라

| 문서 | 이슈 · PR | 내용 |
|---|---|---|
| [01-db-setup.md](infra/01-db-setup.md) | #1 · #2 | 환경 파일, DB, Flyway 설정 |
| [05-coderabbit.md](infra/05-coderabbit.md) | #5 · #6 | CodeRabbit 리뷰 설정 |
| [09-docker.md](infra/09-docker.md) | #9 · #10 | 앱 컨테이너화 |
| [11-mysql.md](infra/11-mysql.md) | #11 · #12 | DB 를 MySQL 8.4 로 변경 |
| [14-ci.md](infra/14-ci.md) | #14 · #15 | GitHub Actions CI |
| [16-cd-image.md](infra/16-cd-image.md) | #16 · #17 | 이미지를 Artifact Registry 에 올리기 |
| [18-cd-deploy.md](infra/18-cd-deploy.md) | #18 · #19 | 서버 자동 배포 |
| [20-nginx-proxy.md](infra/20-nginx-proxy.md) | #20 · #21 | Nginx 리버스 프록시 |
| [23-nginx-https.md](infra/23-nginx-https.md) | #23 · #24 | HTTPS 를 Nginx 로 통합 |
| [32-env-file.md](infra/32-env-file.md) | #32 · #33 | 서버의 .env 변수를 앱 컨테이너에 전달 |

팀원이 한 HTTPS(#22)와 Google 로그인(#25)은 여기에 정리하지 않았다. 로그인은 [google-login.md](../auth/google-login.md)를 본다.
