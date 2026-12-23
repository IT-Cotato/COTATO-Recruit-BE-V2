# Nginx 리버스 프록시와 80 포트 (이슈 #20 · PR #21)

| 항목 | 내용 |
|---|---|
| 머지 | 2026-12-21, `develop` |
| 브랜치 | `chore/20-nginx-proxy` |
| 커밋 | `f37f3f8` |
| 변경 | 2개 파일, +38 / -1 |

> HTTPS 를 붙인 뒤의 구성은 [23-nginx-https.md](23-nginx-https.md) 에 있다. 이 문서는 80 만 열었던 시점이다.

## 배경

앱은 `127.0.0.1:8080` 에만 열려 있어 밖에서 접속할 수 없었다. 8080 을 그대로 열지 않고 앞에 프록시를 두었다.

```text
인터넷 ──80──▶ [Nginx] ──8080──▶ [Spring 앱]
                 (서버 안의 도커 네트워크)
```

AWS 의 ALB 가 하는 역할을 서버 안의 컨테이너로 한 것이다.

## 구현 내용

### `deploy/nginx/default.conf` (당시)

핵심은 **앱 컨테이너의 주소가 바뀌어도 따라가는 것**이다. 자동 배포는 `app` 컨테이너를 새로 만들어 내부 IP 가 바뀐다.

```nginx
resolver 127.0.0.11 valid=5s ipv6=off;   # 도커 내장 DNS

location / {
    set $app http://app:8080;            # 변수에 담아야 요청할 때마다 찾는다
    proxy_pass $app;
}
```

`proxy_pass http://app:8080;` 처럼 직접 적으면 Nginx 가 시작할 때 한 번만 주소를 찾는다.

### compose

- `nginx` 서비스 추가 (`nginx:1.30-alpine`)
- `app` 에 `depends_on` 을 걸지 않는다. 걸면 Nginx 를 다시 띄울 때 앱까지 새로 만들어진다.
- 접속 로그를 10MB × 3개로 제한한다. 디스크가 차지 않게 한다.

```bash
# 설정을 바꿨을 때
docker compose -f docker-compose.prod.yml up -d --no-build --force-recreate nginx
```

## 서버·GCP 작업

| 작업 | 내용 |
|---|---|
| 방화벽 규칙 `recruit-allow-web` | tcp:80, 출처 `0.0.0.0/0`, 대상 태그 `recruit-web` |
| 서버 | `recruit-web` 태그 추가 |
| 파일 | compose 와 Nginx 설정을 복사하고 `nginx` 실행 |

방화벽은 태그가 붙은 서버에만 적용된다. AWS 의 Security Group 을 인스턴스에 붙이는 것과 비슷하다.
SSH(22)는 IAP 대역에서만 열려 있다.

## API 변경

없음. 접속 주소만 `http://<서버 IP>/…` 로 생겼다.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| Nginx | 흔하게 쓰이고, HTTPS·무중단 배포까지 이어 갈 수 있다 | 8080 직접 공개, Caddy, GCP 로드밸런서 |
| 8080 은 계속 내부만 | 입구를 하나로 유지한다 | 둘 다 공개 |

## 검증

### 로컬

| 상황 | 결과 |
|---|---|
| health, Swagger UI, api-docs | 200 |
| 없는 경로 | 404 |
| 앱 없이 Nginx 만 | 기동, 502 |
| 앱 주소 변경 (172.21.0.4 → .5) | Nginx 재기동 없이 200 |
| 앱만 force-recreate | Nginx 유지 |

### 서버

| 확인 | 결과 |
|---|---|
| IP 로 Swagger·health | 200 |
| 밖에서 8080 | 접속 안 됨 |
| 앱 교체 뒤 | Nginx 재기동 없이 접속 (교체 중 약 20초 502) |
| 재부팅 | 손대지 않고 접속 (약 80초 중단) |

## 당시 남긴 것

- ~~HTTPS(443)와 `server.forward-headers-strategy`~~ 해결됨 (#24)
- ~~로그인이 없어 누구나 API 호출 가능~~ 해결됨 (#25 에서 기본 차단). Swagger 는 모집 전에 차단한다.

closes #20
