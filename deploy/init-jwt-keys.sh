#!/usr/bin/env bash
# VM의 보호된 배포 디렉터리에서 한 번만 실행한다. 기존 키는 교체하지 않는다.
set -euo pipefail
umask 077

dir=${APP_DIR:-/opt/recruit}/jwt-keys
gid=${JWT_KEY_GID:-10001}
if ! [[ "$gid" =~ ^[1-9][0-9]*$ ]]; then
  echo "JWT_KEY_GID에는 키 전용 그룹의 양수 GID를 지정한다." >&2
  exit 1
fi
# mkdir의 배타적 생성을 이용해 동시 실행과 기존 디렉터리 덮어쓰기를 막는다.
mkdir -m 700 "$dir"
for purpose in access refresh; do
  openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out "$dir/$purpose.pem"
  openssl pkey -in "$dir/$purpose.pem" -pubout -out "$dir/$purpose-public.pem"
done
chgrp "$gid" "$dir"/*.pem
chmod 0440 "$dir"/*.pem
echo "JWT 키 2쌍 생성 완료"
