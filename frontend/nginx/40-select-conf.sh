#!/bin/sh
# Nginx 이미지의 시작 스크립트(/docker-entrypoint.d)로 실행된다.
# 인증서가 있으면 HTTPS 설정, 없으면 HTTP 전용 설정을 쓴다.
# → 인증서를 처음 받은 뒤에는 `docker compose restart nginx`로 다시 고르게 한다 (scripts/init-cert.sh가 해 줌)
set -eu

SRC=/etc/nginx/commitmate
OUT=/etc/nginx/conf.d/default.conf
DOMAIN="${DOMAIN:-}"

if [ -n "$DOMAIN" ] && [ -f "/etc/letsencrypt/live/$DOMAIN/fullchain.pem" ]; then
  # ${DOMAIN}만 바꾼다 ($host 같은 Nginx 변수는 그대로 둠)
  envsubst '${DOMAIN}' < "$SRC/https.conf.template" > "$OUT"
  echo "$0: HTTPS 설정 사용 ($DOMAIN)"
else
  envsubst '${DOMAIN}' < "$SRC/http-only.conf.template" > "$OUT"
  echo "$0: 인증서가 없어 HTTP 전용 설정 사용 (DOMAIN=${DOMAIN:-비어 있음})"
fi
