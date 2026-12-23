#!/usr/bin/env bash
# 저장소의 latest 이미지가 바뀌었으면 앱을 교체한다.
# 교체한 앱이 헬스체크에 실패하면 마지막으로 정상이던 이미지로 되돌리고, 실패한 이미지는 다시 시도하지 않는다.
#
# 서버에서는 recruit-deploy.timer 가 1분마다 실행한다.
# 인증 전환 시 같은 이미지로 deploy.sh check-jwt / jwt / session 을 실행한다.
set -euo pipefail

APP_DIR=${APP_DIR:-/opt/recruit}
ENV_FILE=${ENV_FILE:-$APP_DIR/.env}
REGISTRY=${REGISTRY:-us-west1-docker.pkg.dev}
IMAGE=${IMAGE:-$REGISTRY/cotato-recruit-v2-261129-4477/recruit-images/recruit-app:latest}
PULL=${PULL:-1}                   # 로컬에서 시험할 때만 0
WAIT_TIMEOUT=${WAIT_TIMEOUT:-180} # 헬스체크를 기다리는 시간(초)
CONTAINER=${CONTAINER:-recruit-app}
GOOD=$CONTAINER:good              # 마지막으로 헬스체크를 통과한 이미지
FAILED_MARK=$APP_DIR/failed-image # 마지막으로 실패한 이미지 ID
MODE_FILE=$APP_DIR/auth-mode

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

compose() {
  local image=$1 mode=$2
  shift 2
  local files=(-f "$APP_DIR/docker-compose.prod.yml")
  if [ "$mode" = jwt ]; then
    files+=(-f "$APP_DIR/docker-compose.jwt.yml")
  elif [ "$mode" = session ]; then
    # 명시적으로 세션 복귀를 선택한 경우에만 기존 include를 무시한다.
    local -x SPRING_PROFILES_INCLUDE=""
  fi
  RECRUIT_ENV_FILE="$ENV_FILE" APP_IMAGE="$image" \
    docker compose --env-file "$ENV_FILE" "${files[@]}" "$@"
}

# 기존 앱을 내리기 전에 호스트 키 쌍, 앱 설정·권한, 실제 Redis 인증을 차례로 확인한다.
check_jwt() {
  local image=$1 dir=$APP_DIR/jwt-keys purpose
  compose "$image" jwt config --quiet || return 1
  for purpose in access refresh; do
    grep -qx -- '-----BEGIN PRIVATE KEY-----' "$dir/$purpose.pem" || {
      log "$purpose 개인키의 PKCS#8 형식을 확인한다."; return 1;
    }
    openssl pkey -in "$dir/$purpose.pem" -passin pass: -pubout \
      | cmp -s - "$dir/$purpose-public.pem" || {
        log "$purpose 공개키와 개인키가 일치하지 않는다."; return 1;
      }
    openssl rsa -pubin -in "$dir/$purpose-public.pem" -noout -text \
      | awk -F '[()]' '/Public-Key:/ { bits=$2+0 } END { exit (bits < 2048) }' || {
        log "$purpose 키는 2048비트 이상의 RSA여야 한다."; return 1;
      }
  done
  if cmp -s "$dir/access-public.pem" "$dir/refresh-public.pem"; then
    log "Access와 Refresh 서명 키가 같다."
    return 1
  fi
  compose "$image" jwt run --rm --no-deps -T --entrypoint sh app -ec '
    : "${GOOGLE_CLIENT_ID:?GOOGLE_CLIENT_ID is required}"
    : "${GOOGLE_CLIENT_SECRET:?GOOGLE_CLIENT_SECRET is required}"
    : "${PROD_DB_PASSWORD:?PROD_DB_PASSWORD is required}"
    case "$GOOGLE_REDIRECT_URI" in
      https://?*/login/oauth2/code/google) ;;
      *) echo "Check HTTPS Google callback" >&2; exit 1 ;;
    esac
    case "$FRONTEND_BASE_URL" in
      https://?*) ;;
      *) echo "Check HTTPS frontend origin" >&2; exit 1 ;;
    esac
    for key in "$JWT_ACCESS_PRIVATE_KEY_PATH" "$JWT_ACCESS_PUBLIC_KEY_PATH" \
               "$JWT_REFRESH_PRIVATE_KEY_PATH" "$JWT_REFRESH_PUBLIC_KEY_PATH"; do
      test -f "$key" && test -r "$key" && test ! -w "$key" || exit 1
    done' || return 1
  # 비영속 Redis 재생성은 전체 로그아웃을 유발한다. 실행 중인 인스턴스를 그대로 검사한다.
  compose "$image" jwt up -d --no-recreate --wait --wait-timeout "$WAIT_TIMEOUT" redis || return 1
  compose "$image" jwt run --rm --no-deps -T --entrypoint sh redis -ec \
    'REDISCLI_AUTH="$REDIS_PASSWORD" timeout 5 redis-cli -h redis ping | grep -qx PONG'
}

start() {
  local image=$1 mode=$2
  compose "$image" "$mode" up -d --no-build --no-deps --force-recreate \
    --wait --wait-timeout "$WAIT_TIMEOUT" app || return 1
  if [ "$mode" = jwt ]; then
    # health가 UP이어도 JWT를 지원하지 않는 이미지일 수 있다. 쿠키 값은 출력하지 않는다.
    docker exec "$CONTAINER" curl -fsS -D - -o /dev/null http://localhost:8080/api/auth/csrf \
      | grep -i '^set-cookie: __Host-RECRUIT_CSRF=' >/dev/null
  fi
}

image_id() { docker image inspect -f '{{.Id}}' "$1" 2>/dev/null || true; }

# 환경 파일 없이 띄우면 DB 접속에 실패해 멀쩡한 이미지를 실패로 기록하게 된다.
if [ ! -f "$ENV_FILE" ]; then
  log "환경 파일이 없어 배포하지 않는다: $ENV_FILE"
  exit 1
fi

# 타이머와 수동 전환은 동일한 잠금을 사용한다. 프로세스 종료 시 잠금도 해제된다.
exec 9>"$APP_DIR/deploy.lock"
flock -n 9 || { log "다른 배포가 진행 중이거나 잠금을 얻지 못했다."; exit 1; }
# 전환 전에는 Redis 연결만 먼저 켠 기존 배포도 그대로 둔다.
mode=default
if [ -f "$MODE_FILE" ]; then
  mode=$(cat "$MODE_FILE")
  case "$mode" in
    session|jwt) ;;
    *) log "저장된 인증 방식을 확인한다."; exit 1 ;;
  esac
fi
current=$(docker container inspect -f '{{.Image}}' "$CONTAINER" 2>/dev/null || true)

# 수동 전환은 latest와 분리한다. 새 버전 배포와 인증 방식 변경을 동시에 하지 않는다.
if [ "$#" -gt 0 ]; then
  if [ "$#" -ne 1 ] || ! [[ "$1" =~ ^(check-jwt|jwt|session)$ ]]; then
    log "사용법: deploy.sh [check-jwt|jwt|session]"
    exit 2
  fi
  [ -n "$current" ] || { log "전환할 앱 컨테이너가 없다."; exit 1; }
  snapshot=$CONTAINER:auth-switch
  docker tag "$current" "$snapshot"
  if [ "$1" != session ]; then
    if ! check_jwt "$snapshot"; then
      log "JWT 사전 점검 실패. 기존 앱을 유지한다."
      exit 1
    fi
    log "JWT 사전 점검 통과"
    [ "$1" != check-jwt ] || exit 0
  fi
  # 같은 이미지에서도 설정을 다시 읽는다. 새 모드는 검증에 성공한 뒤에만 확정한다.
  next=$(mktemp "$APP_DIR/auth-mode.XXXXXX")
  trap 'rm -f "$next"' EXIT
  printf '%s\n' "$1" >"$next"
  if start "$snapshot" "$1" && mv "$next" "$MODE_FILE"; then
    log "인증 방식 적용 완료: $1"
    exit 0
  fi
  log "전환 실패. 직전 인증 방식으로 복구한다: $mode"
  if ! start "$snapshot" "$mode"; then
    log "직전 방식도 기동 실패. 환경 파일과 의존 서비스 확인 필요."
  fi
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

if [ -f "$FAILED_MARK" ] && [ "$(cat "$FAILED_MARK")" = "$new" ]; then
  # 실패했던 이미지는 그 뒤에 환경 파일을 고쳤을 때만 다시 시도한다.
  [ "$ENV_FILE" -nt "$FAILED_MARK" ] || exit 0
elif [ "$new" = "$current" ]; then
  exit 0
fi

good=$(image_id "$GOOD")
if [ "$mode" = jwt ] && ! check_jwt "$IMAGE"; then
  log "JWT 사전 점검 실패. 기존 앱을 유지한다."
  exit 1
fi
log "새 이미지를 배포한다: $new ($mode)"

if start "$IMAGE" "$mode"; then
  docker tag "$new" "$GOOD"
  rm -f "$FAILED_MARK"
  # 더 쓰지 않는 직전 이미지를 지운다. 필요하면 저장소에서 커밋 SHA 태그로 다시 받는다.
  if [ -n "$good" ] && [ "$good" != "$new" ]; then
    docker image rm "$good" >/dev/null 2>&1 || true
  fi
  log "배포 완료"
  exit 0
fi

log "앱 기동 또는 인증 확인 실패. 앱 로그는 서버에서 별도로 확인한다."
echo "$new" >"$FAILED_MARK"

if [ -n "$good" ] && [ "$good" != "$new" ]; then
  log "마지막으로 정상이던 이미지로 되돌린다: $good"
  if start "$GOOD" "$mode"; then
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
