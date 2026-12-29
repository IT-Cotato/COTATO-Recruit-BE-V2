# 작업 기록 (kangcheolung)

PR 별로 무엇을, 왜, 어떻게 했는지 정리한 문서다. 파일 이름의 숫자는 이슈 번호다.

## 문서 목록

작업 종류별로 폴더를 나눈다. 새 문서는 해당 폴더에 넣고 아래 표에 한 줄을 더한다.

### 인프라 (`infra/`)

| 문서 | 이슈 · PR | 내용 |
|---|---|---|
| [01-db-setup.md](infra/01-db-setup.md) | #1 · #2 | DB 연동, 환경 설정, 프로필 |
| [05-coderabbit.md](infra/05-coderabbit.md) | #5 · #6 | 자동 코드 리뷰 |
| [09-docker.md](infra/09-docker.md) | #9 · #10 | Dockerfile, 운영용 compose |
| [11-mysql.md](infra/11-mysql.md) | #11 · #12 | PostgreSQL → MySQL |
| [14-ci.md](infra/14-ci.md) | #14 · #15 | 자동 빌드·테스트 |
| [16-cd-image.md](infra/16-cd-image.md) | #16 · #17 | 이미지 빌드와 업로드 |
| [18-cd-deploy.md](infra/18-cd-deploy.md) | #18 · #19 | 서버 자동 배포와 복귀 |
| [20-nginx-proxy.md](infra/20-nginx-proxy.md) | #20 · #21 | 리버스 프록시, 80 포트 |
| [23-nginx-https.md](infra/23-nginx-https.md) | #23 · #24 | HTTPS 통합, 인증서 |
| [32-env-file.md](infra/32-env-file.md) | #32 · #33 | 환경 파일의 변수를 앱에 통째로 전달 |

### 백엔드 (`backend/`)

| 문서 | 이슈 · PR | 내용 |
|---|---|---|
| [03-base-setup.md](backend/03-base-setup.md) | #3 · #4 | 공통 응답, 예외, BaseEntity, CORS, Security, Swagger |
| [07-exception-response.md](backend/07-exception-response.md) | #7 · #8 | 예외 응답 버그 2건 |
| [56-domain-entities.md](backend/56-domain-entities.md) | #56 · #57 | 도메인 엔터티 17개, 테이블 생성 |
| [60-recruitment-create.md](backend/60-recruitment-create.md) | #60 · #61 | 모집 공고 등록·임시저장 API |
| [62-recruitment-query.md](backend/62-recruitment-query.md) | #62 · #63 | 모집 공고 목록·상세 조회 API |
| [64-recruitment-manage.md](backend/64-recruitment-manage.md) | #64 · #65 | 모집 공고 수정·삭제·조기 마감·다시 모집 API |

팀원이 올린 HTTPS 첫 연결(#22)과 Google 로그인(#25)은 여기에 정리하지 않았다. 로그인은 [google-login.md](../auth/google-login.md) 에 있다.

## 지금의 전체 구성 (2026-12-22)

```text
PR ──▶ CI(빌드·테스트) ──머지──▶ CD(이미지 빌드) ──▶ Artifact Registry
                                                          ▲ 1분마다 확인
사용자 ─https─▶ recruit-api.cotato.kr                     │
                     │                                    │
              [ recruit-vm-01 ] ──────────────────────────┘
               Nginx(80,443) ─▶ 앱(8080) ─사설 IP─▶ Cloud SQL (MySQL 8.4)
               certbot(인증서 갱신)
```

## PR 없이 GCP 에서 직접 만든 것

코드에 남지 않아서 여기에 적는다. 프로젝트 `cotato-recruit-v2-261129-4477`, 지역 `us-west1`.

### 서버와 네트워크

| 자원 | 설정 |
|---|---|
| `recruit-vm-01` | `us-west1-b`, `e2-small`, Ubuntu 24.04, 30GB(`pd-standard`) |
| 고정 IP `recruit-ip` | `136.67.143.253` |
| `recruit-allow-iap-ssh` | tcp:22, IAP 대역(`35.235.240.0/20`)만 |
| `recruit-allow-web` | tcp:80, 전체 |
| `recruit-api-https` | tcp:443, 전체 (#22 때 팀원이 만듦) |

서버 접속:

```bash
gcloud compute ssh recruit-vm-01 --project cotato-recruit-v2-261129-4477 --zone us-west1-b --tunnel-through-iap
```

### Cloud SQL `recruit-mysql` (AWS 의 RDS)

| 항목 | 설정 |
|---|---|
| 버전, 등급 | MySQL 8.4, Enterprise, `db-g1-small`, 단일 영역 |
| 디스크 | SSD 10GB, 자동 증가 |
| 접속 | **공인 IP 없음.** 내부(사설) IP 로만. VPC 피어링 대역 `recruit-sql-range` |
| 백업 | 매일 18:00 UTC(한국 03:00), 바이너리 로그 켬 |
| 삭제 방지 | 켬 |
| DB | `recruit` (`utf8mb4`) |

밖에서 접속되지 않는 것을 확인했다(2026-12-22). DB 도구로 직접 붙으려면 서버를 거쳐야 한다.
백업에서 복구하는 시험은 아직 하지 않았다(4단계).

### Cloud Storage `cotato-recruit-v2-files` (AWS 의 S3)

| 항목 | 설정 |
|---|---|
| 지역, 등급 | `us-west1`, Standard |
| 공개 접근 | 차단, 버킷 단위 권한 |
| 삭제 복구 | 7일 |
| 권한 | 서버 계정에 `storage.objectUser` |

서버 계정으로 쓰기·읽기·삭제가 되고, 로그인 없이 읽으면 403 인 것을 확인했다.
앱의 업로드 코드, 프론트 CORS, 임시 URL 설정은 업로드 기능을 만들 때 한다.

### 저장소와 계정

| 자원 | 용도 |
|---|---|
| Artifact Registry `recruit-images` | 앱 이미지 |
| `recruit-github-deploy` | GitHub Actions 용. 저장소 쓰기만 |
| `recruit-vm-runtime` | 서버용. 저장소 읽기, 버킷 객체 읽기·쓰기 |
| Workload Identity `github-pool` | 이 레포의 `develop` 만 허용 |

### 도메인

| 항목 | 내용 |
|---|---|
| `cotato.kr` 구매 | 가비아 |
| DNS 관리 | GCP Cloud DNS (네임서버 `ns-cloud-d*.googledomains.com`), **리크루팅 프로젝트가 아닌 다른 프로젝트** |
| `recruit-api.cotato.kr` | A 레코드 → `136.67.143.253` |

가비아의 DNS 화면에 레코드를 넣어도 반영되지 않는다. DNS 변경은 해당 GCP 프로젝트 권한이 있는 분께 요청한다.

## 남은 일

| 단계 | 할 일 |
|---|---|
| 2 (배포) | 프론트 연결 확인 |
| 3 | 모니터링, 알림 |
| 4 | 백업·복구 시험 |
| 5 | 무중단 배포, 장애 대응 |
| 6 | 부하테스트 |
| 7 | 서버 사양·비용 정리 |

모집 전에 할 것: DB 등급 상향 검토, 운영 Swagger 차단, `develop` 브랜치 보호 규칙.
