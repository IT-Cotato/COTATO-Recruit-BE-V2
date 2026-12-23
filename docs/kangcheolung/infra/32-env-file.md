# 환경 파일의 변수를 앱에 통째로 넘기기 (이슈 #32)

| 항목 | 내용 |
|---|---|
| 브랜치 | `chore/32-env-file` |
| 변경 | `docker-compose.prod.yml` 의 `app` 에 `env_file` 추가 |

## 배경

`docker-compose.prod.yml` 은 `environment:` 에 **이름을 적은 변수만** 앱에 넘긴다.
그래서 변수가 하나 늘 때마다 아래 세 가지를 해야 했다. Google 로그인(#25)과 Redis(#27)처럼 변수는 계속 늘어난다.

```text
서버 .env 에 추가 → compose 의 environment 에 추가 → 그 compose 를 서버에 복사
```

자동 배포는 앱 이미지만 바꾸고 compose 는 직접 복사해야 해서, 빠뜨리면 `.env` 에 값이 있어도 앱이 읽지 못한다.

## 구현 내용

```yaml
env_file:
  - path: .env
    required: false
```

- `path` 는 compose 파일이 있는 폴더 기준이다. 서버에서는 `/opt/recruit/.env` 다.
- `required: false` 라서 파일이 없어도 compose 가 실패하지 않는다. (Docker Compose 2.24 이상. 서버는 2.40.3)
- 기존 `environment:` 는 그대로 뒀다. **같은 이름이면 `environment` 가 우선**해서 `prod` 프로필, `REDIS_HOST=redis` 같은 고정값은 `.env` 로 바뀌지 않는다.

### 앞으로 변수를 추가할 때

| 단계 | 할 일 |
|---|---|
| 1 | 서버의 `.env` 에 값을 추가 |
| 2 | 앱을 다시 만든다 (다음 배포 때 반영. 바로 하려면 [18-cd-deploy.md](18-cd-deploy.md) 의 명령) |
| 3 | 그 변수를 쓰는 코드를 머지 |

순서가 반대면 새 앱이 값을 못 찾아 뜨지 않고, 자동 배포가 이전 버전으로 되돌린다.

## API 변경

없음.

## 설계 결정

| 결정 | 이유 | 다른 선택지 |
|---|---|---|
| `env_file` | 변수를 추가할 때 compose 를 건드리지 않는다 | 변수마다 `environment` 에 추가 |
| 기존 `environment` 유지 | 고정값과 기본값이 여기 있다. 지우면 값이 없을 때의 동작이 달라진다 | 중복 줄 삭제 |
| GitHub Secrets, GCP Secret Manager 는 쓰지 않음 | 서버가 값을 가져오는 장치가 따로 필요하다. 지금은 값이 자주 바뀌지 않는다 | 배포 때 비밀 저장소에서 읽기 |

알아 둘 점: `.env` 에 있는 값은 앱이 쓰지 않아도 모두 앱 컨테이너에 들어간다. 앱과 상관없는 비밀 값은 `.env` 에 넣지 않는다.

## 검증

가짜 값 파일로 같은 설정의 시험용 compose 를 만들어, 컨테이너 안의 환경 변수를 확인했다.

| 상황 | 결과 |
|---|---|
| `environment` 에 없는 새 변수 | 앱에 전달됨 |
| 파일의 `SPRING_PROFILES_ACTIVE=local`, `REDIS_HOST=localhost` | 무시되고 `prod`, `redis` 유지 |
| 작은따옴표로 감싼 `$`, `"`, 공백 | 그대로 전달 |
| 값 파일 없음 | 컨테이너 실행됨 |
| 실제 compose 를 값 파일 없는 폴더에서 `config -q` | 통과 |

## 남은 일

- ~~머지 후 서버에 compose 복사. 서버의 것은 #27 전 파일이라 Redis 서비스 정의도 함께 올라간다(profile 이 걸려 있어 켜지지 않는다). 덮어쓰기 전에 서버에서 직접 고친 내용이 있는지 비교한다.~~ 해결됨 (2026-12-22, 직접 고친 내용 없음. 이전 파일은 서버의 `backup-pre-env-file/` 에 있다)
- ~~앱을 다시 만든 뒤 health 와 로그인 시작 확인~~ 해결됨 (2026-12-22, 같은 이미지로 다시 만듦. health 200, 로그인 시작 302, ERROR 로그 없음)

환경 파일에만 적은 새 변수가 서버에서 전달되는 것은 아직 확인하지 않았다. 그런 변수가 생기면 확인한다.

Refs #32
