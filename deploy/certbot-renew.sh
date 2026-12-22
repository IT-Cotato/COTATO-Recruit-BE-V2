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
# reload 는 요청만 보내고 끝나 실패를 알 수 없다. 새 인증서와 설정을 먼저 읽어 보고, 문제가 있으면 여기서 실패한다.
compose exec -T nginx nginx -t
compose exec -T nginx nginx -s reload
