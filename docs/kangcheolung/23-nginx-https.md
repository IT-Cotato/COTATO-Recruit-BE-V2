# HTTPS 를 Nginx 로 통합 (이슈 #23 · PR #24)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-12-22, `develop` |
| 서버 전환 | 2026-12-22 |
| 브랜치 | `chore/23-nginx-https` |
| 커밋 | `7be8c69` 앱 설정, `bb9f8d6` Nginx 통합, `144551a` develop 병합, `58bf268` 헤더·갱신 검사 |
| 변경 | 9개 파일, +124 / -41 |

## 배경

도메인 `recruit-api.cotato.kr` 이 서버에 연결된 뒤, 팀원의 #22 가 443 에 **Caddy** 를 추가했다.
그래서 80 은 Nginx, 443 은 Caddy 로 프록시가 두 개였다.

| 두 개일 때의 문제 |
|---|
| 설정을 두 곳에서 관리한다 |
| 접속 제한 등을 한쪽에만 걸면 다른 입구로 우회된다 |
| 무중단 배포 때 앱을 바꾸는 지점이 두 곳이 된다 |

Nginx 하나로 합쳤다.

```text
전:   80 ─▶ Nginx ─┐            후:   80 ─▶ Nginx ─▶ https 로 넘김
                   ├─▶ 앱              443 ─▶ Nginx ─▶ 앱
     443 ─▶ Caddy ─┘
```

## 구현 내용

### 1. 앱 설정 (`application-prod.yml`)

```yaml
server:
  forward-headers-strategy: framework
```

HTTPS 는 프록시에서 풀리고 앱은 `http` 로 받는다. 그래서 앱은 자기 주소를 `http://` 로 알고 있었고,
`Origin: https://recruit-api.cotato.kr` 인 POST 를 **다른 출처로 판단해 `403 Invalid CORS request`** 를 냈다.
프록시가 보내는 `X-Forwarded-Proto` 를 앱이 쓰게 해서 고쳤다.

### 2. `deploy/nginx/default.conf`

| 포트 | 동작 |
|---|---|
| 80 | `/.well-known/acme-challenge/` 만 응답, 나머지는 `308` → `https://recruit-api.cotato.kr` |
| 443 | TLS 1.2·1.3, HTTP/2, `app:8080` 으로 전달 |

`308` 은 POST 의 메서드와 본문을 유지한 채 넘긴다. IP 로 들어온 http 요청도 도메인으로 넘어간다.

### 3. 헤더 위조 방지

앱이 `X-Forwarded-*` 를 믿게 되면, 요청자가 이 헤더를 직접 보내 scheme 과 host 를 속일 수 있다. CodeRabbit 이 지적했다.

```nginx
proxy_set_header X-Forwarded-For $remote_addr;   # 덮어쓰기
proxy_set_header X-Forwarded-Proto $scheme;      # 덮어쓰기
proxy_set_header Forwarded "";                   # 아래는 지우기
proxy_set_header X-Forwarded-Host "";
proxy_set_header X-Forwarded-Port "";
proxy_set_header X-Forwarded-Prefix "";
proxy_set_header X-Forwarded-Ssl "";
```

Nginx 가 맨 바깥 프록시라서 성립한다. 앞에 로드밸런서를 두게 되면 다시 검토해야 한다.

### 4. 인증서 (Let's Encrypt + certbot)

- `certbot` 서비스에 profile 을 걸어 평소 `up` 에는 뜨지 않는다.
- HTTP 확인(webroot) 방식이라 **발급·갱신 중에도 Nginx 를 내리지 않는다.**
- 인증서는 90일짜리다. `recruit-certbot.timer` 가 하루 두 번(03시·15시 UTC, 최대 1시간 지연) 확인한다.

```sh
compose run --rm --no-deps -T certbot renew "$@"
compose exec -T nginx nginx -t          # 새 인증서·설정을 먼저 읽어 본다
compose exec -T nginx nginx -s reload
```

`reload` 는 요청만 보내고 끝나 실패를 알 수 없어서 `nginx -t` 를 먼저 실행한다.

### 5. `bootstrap.conf` — 처음 발급할 때

인증서 파일이 없으면 `default.conf` 로는 Nginx 가 뜨지 않는다. 그래서 80 만 여는 설정을 따로 두었다.
`HTTPS_PORT` 는 다른 프록시가 443 을 쓰는 동안 비켜 띄우기 위한 변수다.

### 삭제한 파일

`deploy/compose.https.yml`, `deploy/caddy/Caddyfile`

## 새 서버에서 인증서 발급하는 순서

먼저 `docker-compose.prod.yml`, `deploy/nginx/` 의 두 설정, `.env` 가 서버의 `/opt/recruit` 에 있어야 한다.
갱신에 쓰는 파일 세 개는 내 컴퓨터(레포 루트)에서 서버의 홈 폴더로 복사해 둔다.

```bash
gcloud compute scp deploy/certbot-renew.sh deploy/recruit-certbot.service deploy/recruit-certbot.timer recruit-vm-01: \
  --project cotato-recruit-v2-261129-4477 --zone us-west1-b --tunnel-through-iap
```

아래부터는 서버에서 실행한다.

```bash
cd /opt/recruit
# 1. 발급용 설정으로 Nginx 띄우기 (443 을 다른 곳이 쓰면 HTTPS_PORT 도)
sudo NGINX_CONF=bootstrap.conf HTTPS_PORT=127.0.0.1:8443 \
  docker compose -f docker-compose.prod.yml up -d --no-build --no-deps --force-recreate nginx
# 2. 시험 발급 (발급 횟수 제한을 아끼기 위해 먼저)
sudo docker compose -f docker-compose.prod.yml run --rm --no-deps certbot certonly \
  --webroot -w /var/www/certbot -d recruit-api.cotato.kr \
  --agree-tos --register-unsafely-without-email --non-interactive --dry-run
# 3. 같은 명령에서 --dry-run 만 빼고 실제 발급
# 4. 다른 프록시가 443 을 쓰고 있으면 먼저 멈춘다. 안 멈추면 5번이 실패한다. (여기서부터 https 가 잠깐 끊긴다)
sudo docker stop <프록시 컨테이너 이름>
# 5. 변수 없이 다시 띄우기
sudo docker compose -f docker-compose.prod.yml up -d --no-build --no-deps --force-recreate nginx
# 6. 갱신 파일 설치
sudo install -m 755 ~/certbot-renew.sh /opt/recruit/certbot-renew.sh
sudo install -m 644 ~/recruit-certbot.service ~/recruit-certbot.timer /etc/systemd/system/
sudo systemctl daemon-reload
# 7. 갱신 타이머 켜기
sudo systemctl enable --now recruit-certbot.timer
```

스크립트를 `bash -s` 로 넘겨 실행할 때는 `docker compose run` 뒤에 `</dev/null` 을 붙인다.
붙이지 않으면 `compose run` 이 남은 스크립트를 입력으로 읽어 중간에서 끝난다.

## 운영 서버 전환 기록

| 순서 | 작업 |
|---|---|
| 1 | 기존 compose 와 Nginx 설정을 `/opt/recruit/backup-pre-nginx-https/` 에 백업 |
| 2 | 새 파일 설치 |
| 3 | 발급용 설정으로 Nginx 재기동 (443 은 Caddy 가 계속 처리) |
| 4 | 시험 발급 → 실제 발급 |
| 5 | Caddy 중지, Nginx 를 `default.conf` 로 재기동 |
| 6 | 갱신 타이머 켜기 |

### 되돌리는 방법 (전환 때 쓰지 않아 시험하지 않음)

Caddy 컨테이너(`recruit-https-1`)가 멈춘 상태로 남아 있는 동안 가능하다.

```bash
sudo NGINX_CONF=bootstrap.conf HTTPS_PORT=127.0.0.1:8443 \
  docker compose -f docker-compose.prod.yml up -d --no-build --no-deps --force-recreate nginx
sudo docker start recruit-https-1
```

## API 변경

없음. 접속 주소가 `https://recruit-api.cotato.kr` 이 됐다.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| Nginx 로 통합 | 흔히 쓰이고 이후 무중단 배포와 이어진다 | Caddy 로 통합 (인증서 관리가 자동이라 작업이 적음) |
| certbot webroot | Nginx 를 내리지 않고 발급 | standalone (80 을 비워야 함) |
| 이메일 없이 발급 | 등록하지 않기로 함 | 만료 알림용 이메일 등록 |
| `nginx -t` 후 reload | 간단하게 실패를 잡는다 | 갱신 뒤 실제 접속의 인증서까지 확인 |

## 검증

### 로컬 (실제 앱 이미지, 시험용 MySQL, 자체 서명 인증서)

| 상황 | 결과 |
|---|---|
| 인증서 없이 `bootstrap.conf` / `default.conf` | 기동 / 기동 실패(예상) |
| https health, Swagger, api-docs | 200 (HTTP/2) |
| `Origin` 이 https 인 logout POST | `AUTH-005` (CORS 통과, CSRF 검사까지 도달) |
| 가짜 `Forwarded`, `X-Forwarded-*` | 결과 같음 |
| 로그인 시작 | 302, `__Host-RECRUIT_SESSION` 에 `Secure` |
| http 요청 | 308 → https |
| 허용 출처 / 그 밖 | 200 / 403 |
| `nginx -t` 실패 설정 | 스크립트 종료 코드 1, 떠 있는 Nginx 는 계속 응답 |
| 앱만 force-recreate | Nginx 유지 |
| `./gradlew cleanTest build` | 성공, 테스트 46개 |

### 운영

| 확인 | 결과 |
|---|---|
| 전환 중 https 끊김 | 약 2초 |
| 인증서 | Let's Encrypt, 2027-03-22 만료 |
| https health, Swagger, api-docs | 200 |
| http, IP 접속 | 308 → https |
| CSRF 조회 → logout POST | 200 |
| 비로그인 `/api/auth/me` | 401 |
| 허용 출처 / 그 밖 | 200 / 403 |
| 갱신 모의 실행, 서비스 실행 | 성공 |
| 재부팅 | 손대지 않고 자동 복구 (약 86초 끊김) |
| 밖에서 8080 | 접속 안 됨 |

실제 Google 계정 로그인은 확인하지 않았다. 실제 만료가 가까워졌을 때의 갱신은 아직 일어나지 않았다.

## 남은 이슈

- [ ] 멈춰 둔 Caddy 컨테이너·볼륨, 서버의 옛 Caddy 파일, 백업 삭제 (며칠 문제가 없으면)
- [ ] 인증서 만료·갱신 실패 알림 (3단계 모니터링)
- [ ] `recruit-api.cotato.kr` 을 바꾸면 `default.conf` 의 도메인과 인증서 경로도 함께 바꿔야 한다

closes #23
