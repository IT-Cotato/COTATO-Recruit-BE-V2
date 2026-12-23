#!/usr/bin/env bash
# 로컬 앱 이미지로 실행한다. 운영 .env, 기존 컨테이너와 포트를 사용하지 않는다.
set -euo pipefail
umask 077
image=${1:?로컬 테스트 이미지 태그가 필요하다}
root=$(cd "$(dirname "$0")/../.." && pwd)
command -v flock >/dev/null
docker image inspect "$image" >/dev/null

work=$(mktemp -d)
project=recruit-test-$(openssl rand -hex 6)
app=$project-app
# 호출자의 DB·OAuth·Compose 환경변수가 테스트에 섞이지 않게 한다.
isolated() {
  env -i PATH="$PATH" HOME="$HOME" APP_DIR="$work" COMPOSE_PROJECT_NAME="$project" \
    CONTAINER="$app" IMAGE="$image" APP_IMAGE="$image" PULL=0 JWT_KEY_GID="$gid" "$@"
}
compose() {
  isolated docker compose --env-file "$work/.env" -f "$work/docker-compose.prod.yml" \
    --profile db --profile redis "$@"
}
deploy() { isolated bash "$root/deploy/deploy.sh" "$@"; }
cleanup() {
  compose down -v --remove-orphans
  docker image rm "$app:good" "$app:auth-switch" >/dev/null 2>&1 || true
  rm -rf "$work"
}
gid=$(id -g)
if [ "$gid" = 0 ]; then gid=10001; fi
cd "$work"
# 테스트 프로젝트 안에서만 이름을 바꾸고 앱 포트를 공개하지 않는다.
awk -v project="$project" '
  /^  [a-z]+:$/ { in_app = ($1 == "app:") }
  in_app && (/^    ports:$/ || /^      - "127\.0\.0\.1:/) { next }
  /^    container_name:/ { sub(/recruit-/, project "-") }
  { print }
  /^  (mysql|app|redis):$/ { print "    logging: {driver: \"none\"}" }
' "$root/docker-compose.prod.yml" >docker-compose.prod.yml
cp "$root/docker-compose.jwt.yml" .
cat >.env <<EOF
DB_PASSWORD=$(openssl rand -hex 24)
REDIS_PASSWORD=$(openssl rand -hex 24)
GOOGLE_CLIENT_ID=$(openssl rand -hex 16)
GOOGLE_CLIENT_SECRET=$(openssl rand -hex 24)
GOOGLE_REDIRECT_URI=https://api.example.test/login/oauth2/code/google
FRONTEND_BASE_URL=https://web.example.test
EOF
trap cleanup EXIT
isolated bash "$root/deploy/init-jwt-keys.sh"
compose up -d --wait mysql
deploy
app_id() { docker container inspect -f '{{.Id}}' "$app"; }
contract() {
  docker exec "$app" curl -fsS http://localhost:8080/v3/api-docs/members \
    | grep -F "\"$1\"" >/dev/null
}
contract sessionCookie
original=$(app_id)
mv jwt-keys/access-public.pem held.pem
if deploy jwt; then exit 1; fi
test "$(app_id)" = "$original"
mv held.pem jwt-keys/access-public.pem
echo "키 누락 시 기존 앱 유지 확인"

deploy check-jwt
test "$(app_id)" = "$original"
redis=$(compose ps -q redis)
test -n "$redis"
deploy jwt
contract bearerAuth
test "$(cat auth-mode)" = jwt
active=$(app_id)
deploy
test "$(app_id)" = "$active"
echo "같은 이미지에서 JWT 전환과 타이머 재실행 확인"

deploy session
contract sessionCookie
test "$(cat auth-mode)" = session
test "$(compose ps -q redis)" = "$redis"
echo "세션 복귀와 Redis 컨테이너 유지 확인"
