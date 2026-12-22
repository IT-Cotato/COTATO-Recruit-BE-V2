#!/bin/sh
# 인증서가 만료에 가까우면 갱신하고 nginx 가 새 파일을 읽게 한다. 서버의 /opt/recruit 에 둔다.
# certbot 은 만료가 멀면 아무것도 하지 않으므로 자주 실행해도 된다.
set -eu

APP_DIR=${APP_DIR:-/opt/recruit}
ENV_FILE=${ENV_FILE:-$APP_DIR/.env}

compose() {
  docker compose --env-file "$ENV_FILE" -f "$APP_DIR/docker-compose.prod.yml" "$@"
}

compose run --rm --no-deps -T certbot renew "$@"
compose exec -T nginx nginx -s reload
