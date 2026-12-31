# 인프라 구조

2026-12-31 기준. 저장소의 설정 파일과 [이슈 문서](../README.md#이슈별-작업-문서)를 바탕으로 적었다.

## 전체 그림

```text
개발자 → GitHub PR → CI(빌드·테스트) → develop 머지
   → CD 가 이미지를 만들어 Artifact Registry 에 올림
   → 서버가 1분마다 확인해 app 컨테이너만 교체 (실패하면 이전 버전으로 복귀)

사용자 → https://recruit-api.cotato.kr (GCP 고정 IP)
   → recruit-vm-01: Nginx(80, 443) → app(8080) → 사설 IP → Cloud SQL (MySQL 8.4)
                    certbot 이 하루 두 번 인증서 확인
```

## GCP 리소스

프로젝트 `cotato-recruit-v2-261129-4477`, 리전 `us-west1`. 아래는 PR 없이 GCP에서 직접 만든 것이다.

| 구분 | 내용 |
|---|---|
| 서버 | `recruit-vm-01` (`us-west1-b`, e2-small, Ubuntu 24.04, 30GB pd-standard) |
| 고정 IP | `recruit-ip` `136.67.143.253` |
| 방화벽 | `recruit-allow-iap-ssh`(22, IAP 대역 `35.235.240.0/20`), `recruit-allow-web`(80), `recruit-api-https`(443, #22 에서 팀원이 추가) |
| DB | Cloud SQL `recruit-mysql`: MySQL 8.4 Enterprise, `db-g1-small`, 단일 영역, SSD 10GB 자동 증가, DB `recruit`(utf8mb4). 사설 IP만(대역 `recruit-sql-range`), 외부 접속 차단 확인(12/22) |
| 백업 | 매일 18:00 UTC 자동 백업 + binlog, 삭제 방지. **복구는 시험하지 않았다** |
| 파일 | 버킷 `cotato-recruit-v2-files`: us-west1 Standard, 공개 접근 차단, 균일 접근, 소프트 삭제 7일. 서버 계정의 읽기·쓰기·삭제와 익명 403 확인. 업로드 코드·CORS·서명 URL은 아직 |
| 이미지 저장소 | Artifact Registry `recruit-images` |
| 계정 | `recruit-github-deploy`(이미지 올리기만), `recruit-vm-runtime`(이미지 읽기, 버킷 객체) |
| GitHub 연동 | Workload Identity `github-pool` (이 레포의 `develop` 만) |
| 도메인 | `cotato.kr`(가비아 구매), DNS는 다른 프로젝트의 Cloud DNS. `recruit-api` A 레코드 |

서버 접속:

```bash
gcloud compute ssh recruit-vm-01 --project cotato-recruit-v2-261129-4477 --zone us-west1-b --tunnel-through-iap
```

## 배포

| 단계 | 파일 | 하는 일 |
|---|---|---|
| CI | `.github/workflows/ci.yml` | `develop` 대상 PR 과 push 에서 MySQL 8.4 를 띄우고 `./gradlew build` |
| CD | `.github/workflows/cd.yml` | CI 성공 뒤 SHA 태그 이미지를 올리고, `develop` 끝일 때만 `latest` 이동 |
| 배포 | `deploy/deploy.sh` + `recruit-deploy.timer` | 새 이미지면 app 교체, 헬스체크 실패 시 직전 정상 이미지로 복귀 |
| 인증 방식 전환 | `deploy.sh check-jwt \| jwt \| session` | [절차](../../auth/production-jwt.md) |

**자동 배포는 app 이미지만 바꾼다.** compose, Nginx 설정, 스크립트, systemd 파일은 서버에 직접 복사해야 한다.

## 서버 구성

`docker-compose.prod.yml`

| 서비스 | 내용 |
|---|---|
| `app` | `127.0.0.1:8080` 만 연다. 서버의 `.env` 를 통째로 받고, 고정값은 `environment` 가 우선한다 |
| `nginx` | 80 → 308 https, 443 TLS. 접속 로그 10MB × 3 |
| `redis` | `redis` 프로필. 인증 저장용 |
| `certbot` | 갱신할 때만 실행 (`deploy/certbot-renew.sh`) |
| `mysql` | `db` 프로필. 시험 서버용이고 운영은 쓰지 않는다 |

이미지는 JRE 17, root 가 아닌 사용자, `TZ=UTC`, `MaxRAMPercentage=75`다.

## 설계 결정

| 결정 | 이유 | 문서 |
|---|---|---|
| 서버가 이미지를 가져온다(pull) | 서버 접속 키를 GitHub 에 두지 않는다 | [18](18-cd-deploy.md) |
| 키 파일 없이 Workload Identity | 유출될 키가 없다 | [16](16-cd-image.md) |
| 운영 DB 는 Cloud SQL, 사설 IP | 자동 백업과 삭제 방지를 켜고, 외부에서 접속할 수 없게 한다 | [09](09-docker.md) |
| 입구는 Nginx 하나 | HTTPS 를 한 곳에서 처리하고 무중단 배포로 이어 간다 | [20](20-nginx-proxy.md), [23](23-nginx-https.md) |
| 환경 값은 서버의 `.env` | 변수를 추가해도 compose 를 안 고친다 | [32](32-env-file.md) |

## 알려진 한계

- 서버가 한 대라 VM 이나 Nginx 가 멈추면 전체가 멈춘다.
- 배포 중 약 20초 끊긴다. 실패한 이미지를 배포하면 새 컨테이너의 실패 판정에 최대 180초가 걸리고, 이전 이미지로 복귀하는 시간이 더해진다. 복귀도 실패할 수 있다.
- 앱을 되돌려도 DB 마이그레이션은 되돌아가지 않는다.
- 배포 실패, 앱 중단, 인증서 만료를 알려 주는 알림이 없다.
- CI 가 실패해도 머지가 막히지 않는다(2026-12-22 확인, `develop` 보호 규칙 없음).
- Nginx 업로드 크기 제한이 기본값(1MB)이다. 파일 업로드 전에 올려야 한다.
