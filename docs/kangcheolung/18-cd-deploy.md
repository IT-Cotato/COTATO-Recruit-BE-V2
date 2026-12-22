# CD 2/2: 서버 자동 배포와 실패 시 복귀 (이슈 #18 · PR #19)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-12-21, `develop` |
| 브랜치 | `chore/18-cd-deploy` |
| 커밋 | `f9ce9ce` compose `image`, `deeb3aa` 스크립트·타이머 |
| 변경 | 4개 파일, +122 / -2 |

## 배경

저장소에 올라온 이미지([16-cd-image.md](16-cd-image.md))를 서버에 반영해야 했다.
GitHub 가 서버에 SSH 로 들어가면 접속 키를 GitHub 에 두고 방화벽을 열어야 하므로, **서버가 스스로 확인해 가져오는 방식**으로 했다.

```text
[GitHub] 이미지 push ──▶ [Artifact Registry]
                                 ▲
                                 │ 1분마다 확인
                           [서버: recruit-deploy.timer]
```

## 구현 내용

### 파일

| 파일 | 서버 위치 |
|---|---|
| `deploy/deploy.sh` | `/opt/recruit/deploy.sh` |
| `deploy/recruit-deploy.service` | `/etc/systemd/system/` |
| `deploy/recruit-deploy.timer` | `/etc/systemd/system/` |
| `docker-compose.prod.yml` | `/opt/recruit/` |

### `deploy.sh` 흐름

```text
.env 없음? ──▶ 중단 (멀쩡한 이미지를 실패로 기록하지 않게)
latest 받기 (VM 서비스 계정의 임시 토큰)
   │
   ├─ 실패 기록과 같은 이미지? ── .env 를 고치지 않았으면 종료
   ├─ 지금 실행 중인 이미지? ──── 종료
   │
   ▼
컨테이너 새로 만들고 healthy 대기 (최대 180초)
   ├─ 성공: recruit-app:good 태그, 직전 이미지 삭제
   └─ 실패: 로그 50줄 출력 → failed-image 에 ID 기록
             ├─ good 있음: good 으로 복귀
             └─ good 없음: 앱 정지
```

### 알아 둘 동작

- **실패한 이미지는 다시 시도하지 않는다.** 기록이 없으면 1분마다 교체와 복귀를 반복하며 접속이 끊긴다.
- **`.env` 를 고치면 다시 시도한다.** 비밀번호 오타처럼 원인이 설정일 때를 위한 것이다.
- 바로 다시 하려면 `/opt/recruit/failed-image` 를 지운다. 정상 이미지(`good`)로 복귀해 있을 때만 통한다.
- **첫 배포가 실패한 경우에는 기록을 지워도 다시 시도하지 않는다.** 멈춘 컨테이너가 남아 있어 "지금 실행 중인 이미지"로 판단하고 끝낸다.
  이때는 기록을 두고 `.env` 를 고친다. 고칠 것이 없으면 `sudo touch /opt/recruit/.env` 로 수정 시각만 바꾼다. (코드를 읽고 정리한 것이며 서버에서 해 보지는 않았다)
- 토큰은 임시 폴더에만 두고 끝나면 지운다. 서버에 키 파일이 없다.
- 타이머는 앞 실행이 끝난 뒤 1분을 센다(`OnUnitInactiveSec`). 실행이 겹치지 않는다.
- 손으로 돌릴 때는 `sudo systemctl start recruit-deploy`.

```bash
journalctl -u recruit-deploy          # 배포 로그
systemctl list-timers recruit-deploy.timer
```

### compose 변경

`image: ${APP_IMAGE:-recruit-app:local}` 를 추가했다. 서버는 `APP_IMAGE` 로 저장소 이미지를 지정해 빌드 없이 띄우고, 없으면 지금처럼 소스에서 빌드한다.

## 서버·GCP 작업

| 작업 | 내용 |
|---|---|
| 서버 | `recruit-vm-01`, `us-west1-b`, `e2-small`, Ubuntu 24.04, 디스크 30GB |
| 서버 계정 | `recruit-vm-runtime`, 저장소 읽기 권한(`artifactregistry.reader`) |
| Cloud SQL | `recruit-mysql`, 사용자 `recruit` 생성 |
| 환경 파일 | `/opt/recruit/.env`, 권한 600(root), 비밀번호는 직접 입력 |

환경 파일은 비밀번호가 화면과 명령 기록에 남지 않게 아래 방식으로 만들었다.

> **주의:** 이 명령은 비밀번호를 작은따옴표로 감싸 그대로 적는다. 비밀번호에 작은따옴표(`'`)나 백슬래시(`\`)가 있으면
> 값이 잘리거나 달라질 수 있다. 그런 문자가 없는 비밀번호를 쓰거나, 파일을 직접 편집해 Compose 의 `.env` 인용 규칙을 따른다.

```bash
gcloud compute ssh recruit-vm-01 --project cotato-recruit-v2-261129-4477 --zone us-west1-b \
  --tunnel-through-iap --ssh-flag=-t \
  --command='read -rsp "DB password: " PW; echo; printf "PROD_DB_URL=\047jdbc:mysql://<Cloud SQL 내부 IP>:3306/recruit?characterEncoding=UTF-8\047\nPROD_DB_USERNAME=\047recruit\047\nPROD_DB_PASSWORD=\047%s\047\n" "$PW" | sudo install -m 600 /dev/stdin /opt/recruit/.env; unset PW'
```

지금은 Google 로그인 변수도 이 파일에 있어야 한다 (#25). 위 명령은 **파일 전체를 덮어쓰므로** 이미 운영 중이면 그대로 실행하지 말고 파일을 편집한다.

`.env` 를 고친 뒤에는 컨테이너를 새로 만들어야 반영된다. 새 이미지가 배포될 때 반영되고, 바로 반영하려면 마지막 정상 이미지로 다시 만든다. (`deploy.sh` 와 같은 방식이며, 이 명령만 따로 실행해 보지는 않았다)

```bash
cd /opt/recruit
sudo APP_IMAGE=recruit-app:good docker compose --env-file .env -f docker-compose.prod.yml \
  up -d --no-build --no-deps --force-recreate app
```

## API 변경

없음.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| 서버가 가져오기(pull) | 서버 접속 키를 GitHub 에 두지 않는다. 배포용 포트를 열지 않는다 | GitHub 에서 SSH 로 배포 |
| systemd 타이머 | 추가 프로그램이 없다. 재부팅 뒤 자동 실행 | cron, Watchtower |
| 복귀 기준은 헬스체크 | 기동 실패와 DB 연결 실패를 잡는다 | 기준 없이 교체 |

## 검증

### 로컬 (가짜 이미지와 시험용 compose)

| 상황 | 결과 |
|---|---|
| 환경 파일 없음 | 배포하지 않음 |
| 첫 배포, 새 정상 이미지 | 교체 성공 |
| 바뀐 것 없음 | 컨테이너 유지 |
| 헬스체크 실패, 바로 죽는 이미지 | 이전 이미지로 복귀 |
| 같은 실패 이미지 | 건너뜀 |
| 첫 배포 실패 | 앱 정지, 환경 파일 수정 후 재시도 |

### 서버

| 확인 | 결과 |
|---|---|
| 첫 배포 | 타이머를 켠 뒤 약 49초에 healthy |
| Cloud SQL 연결 | 성공 (`flyway_schema_history` 생성) |
| Swagger | SSH 터널로 200 |
| 실패 이미지 배포 | 이전 버전으로 복귀, **175초 동안 접속 불가** |
| 재부팅 | 약 150초 뒤 자동 실행 |
| 머지 → 서버 반영 | 약 4분 30초 (PR #21 머지 때) |

## 알려진 한계

- **교체하는 동안 접속이 끊긴다** (약 20초). 실패 이미지는 판정을 기다리는 동안(최대 180초) 더 길게 끊긴다. 무중단 배포는 5단계에서 다룬다.
- **앱을 되돌려도 DB 마이그레이션은 되돌아가지 않는다.** 스키마 변경은 이전 버전과도 동작하게 만들어야 한다.
- **compose, Nginx 설정, 스크립트는 자동 반영되지 않는다.** 바뀌면 서버에 직접 복사해야 한다. 자동 배포는 `app` 이미지만 바꾼다.
- 배포 실패를 알려 주는 알림이 없다 (3단계).
- `deploy.sh` 의 마지막 안내 메시지는 "실패 기록 삭제"로 바로 재시도하라고 하는데, 첫 배포가 실패한 경우에는 맞지 않는다. 코드 수정이 필요하다.
- compose 가 `DB_PASSWORD` 변수가 없다는 경고를 낸다. 운영은 `PROD_DB_PASSWORD` 를 써서 영향이 없다.

closes #18
