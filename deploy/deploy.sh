#!/usr/bin/env bash
# 저장소의 latest 이미지가 바뀌었으면 앱을 교체한다.
# 교체한 앱이 헬스체크에 실패하면 마지막으로 정상이던 이미지로 되돌리고, 실패한 이미지는 다시 시도하지 않는다.
#
# 서버에서는 recruit-deploy.timer 가 1분마다 실행한다.
# 손으로 돌릴 때도 `sudo systemctl start recruit-deploy` 를 써서 두 번 겹쳐 돌지 않게 한다.
set -euo pipefail

APP_DIR=${APP_DIR:-/opt/recruit}
ENV_FILE=${ENV_FILE:-$APP_DIR/.env}
REGISTRY=${REGISTRY:-us-west1-docker.pkg.dev}
IMAGE=${IMAGE:-$REGISTRY/cotato-recruit-v2-261129-4477/recruit-images/recruit-app:latest}
PULL=${PULL:-1}                   # 로컬에서 시험할 때만 0
WAIT_TIMEOUT=${WAIT_TIMEOUT:-180} # 헬스체크를 기다리는 시간(초)
CONTAINER=recruit-app
GOOD=recruit-app:good             # 마지막으로 헬스체크를 통과한 이미지
FAILED_MARK=$APP_DIR/failed-image # 마지막으로 실패한 이미지 ID

log() { echo "[deploy] $*"; }

# VM 서비스 계정의 임시 토큰으로 이미지를 받는다. 토큰은 임시 폴더에만 두고 끝나면 지운다.
pull() (
  config=$(mktemp -d)
  trap 'rm -r "$config"' EXIT
  token=$(curl -fsS -H 'Metadata-Flavor: Google' \
    http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token |
    sed -n 's/.*"access_token":"\([^"]*\)".*/\1/p')
  auth=$(printf 'oauth2accesstoken:%s' "$token" | base64 | tr -d '\n')
  printf '{"auths":{"%s":{"auth":"%s"}}}' "$REGISTRY" "$auth" >"$config/config.json"
  docker --config "$config" pull -q "$IMAGE" >/dev/null
)

# 지정한 이미지로 컨테이너를 새로 만들고 healthy 가 될 때까지 기다린다.
start() {
  APP_IMAGE=$1 docker compose --env-file "$ENV_FILE" -f "$APP_DIR/docker-compose.prod.yml" \
    up -d --no-build --force-recreate --wait --wait-timeout "$WAIT_TIMEOUT" app
}

image_id() { docker image inspect -f '{{.Id}}' "$1" 2>/dev/null || true; }

# 환경 파일 없이 띄우면 DB 접속에 실패해 멀쩡한 이미지를 실패로 기록하게 된다.
if [ ! -f "$ENV_FILE" ]; then
  log "환경 파일이 없어 배포하지 않는다: $ENV_FILE"
  exit 1
fi

if [ "$PULL" != 0 ]; then
  pull
fi

new=$(image_id "$IMAGE")
if [ -z "$new" ]; then
  log "이미지가 없다: $IMAGE"
  exit 1
fi
current=$(docker container inspect -f '{{.Image}}' "$CONTAINER" 2>/dev/null || true)

if [ -f "$FAILED_MARK" ] && [ "$(cat "$FAILED_MARK")" = "$new" ]; then
  # 실패했던 이미지는 그 뒤에 환경 파일을 고쳤을 때만 다시 시도한다.
  [ "$ENV_FILE" -nt "$FAILED_MARK" ] || exit 0
elif [ "$new" = "$current" ]; then
  exit 0
fi

good=$(image_id "$GOOD")
log "새 이미지를 배포한다: $new"

if start "$IMAGE"; then
  docker tag "$new" "$GOOD"
  rm -f "$FAILED_MARK"
  # 더 쓰지 않는 직전 이미지를 지운다. 필요하면 저장소에서 커밋 SHA 태그로 다시 받는다.
  if [ -n "$good" ] && [ "$good" != "$new" ]; then
    docker image rm "$good" >/dev/null 2>&1 || true
  fi
  log "배포 완료"
  exit 0
fi

log "헬스체크 실패. 앱 로그 마지막 50줄:"
docker logs --tail 50 "$CONTAINER" 2>&1 || true
echo "$new" >"$FAILED_MARK"

if [ -n "$good" ] && [ "$good" != "$new" ]; then
  log "마지막으로 정상이던 이미지로 되돌린다: $good"
  if start "$GOOD"; then
    log "이전 버전으로 복귀했다."
  else
    log "이전 버전도 뜨지 않는다. 직접 확인해야 한다."
  fi
else
  log "되돌릴 이미지가 없어 앱을 멈춘다."
  docker stop "$CONTAINER" >/dev/null 2>&1 || true
fi
log "새 이미지가 올라오거나 환경 파일을 고치면 다시 시도한다. (바로 다시 하려면 $FAILED_MARK 삭제)"
exit 1
