#!/usr/bin/env bash
# D-8: 서버에서 처음 한 번 Let's Encrypt 인증서를 받고 Nginx를 HTTPS로 전환한다.
# 갱신은 certbot 컨테이너가 자동으로 하므로 이 스크립트는 다시 돌릴 필요 없다.
#   bash scripts/init-cert.sh --staging   # 먼저 연습용 인증서로 절차 확인 (발급 횟수 제한에 안 걸림)
#   bash scripts/init-cert.sh             # 실제 인증서 (연습용이 있으면 교체)
# 전제: .env에 DOMAIN, 도메인이 서버 공인 IP를 가리킴, 보안 그룹 80·443 열림, `docker compose up -d`로 nginx가 떠 있음
set -euo pipefail

APP_DIR="${APP_DIR:-$HOME/commitMate}"
cd "$APP_DIR"

# .env 값 읽기. docker compose와 같은 규칙: 따옴표 안은 그대로, 따옴표 없는 값은 공백 뒤 # 부터 주석으로 버림
env_value() {
  local v
  v=$(grep -E "^$1=" .env | tail -1 | cut -d= -f2- | tr -d '\r') || true
  v="${v#"${v%%[![:space:]]*}"}"   # 앞 공백을 먼저 지운다 (DOMAIN= "a.org" 도 따옴표 값으로 읽게)
  case "$v" in
    \"*) v=${v#\"}; v=${v%%\"*} ;;
    \'*) v=${v#\'}; v=${v%%\'*} ;;
    *) v=$(sed -E 's/(^|[[:space:]])#.*$//; s/^[[:space:]]+//; s/[[:space:]]+$//' <<< "$v") ;;
  esac
  printf '%s' "$v"
}
DOMAIN=$(env_value DOMAIN)
EMAIL=$(env_value CERTBOT_EMAIL)

if [ -z "$DOMAIN" ]; then
  echo "::error::.env에 DOMAIN이 없습니다 (예: DOMAIN=commitmate.duckdns.org)"
  exit 1
fi

MODE=(--keep-until-expiring)
if [ "${1:-}" = "--staging" ]; then
  MODE+=(--staging)
  echo "연습용(staging) 인증서를 받습니다. 브라우저는 신뢰하지 않는 인증서로 표시합니다"
elif docker compose run --rm --no-deps --entrypoint grep certbot -q acme-staging "/etc/letsencrypt/renewal/$DOMAIN.conf" 2>/dev/null; then
  # 연습용 인증서가 남아 있으면 만료 전이라도 실제 인증서로 바꾼다
  MODE=(--force-renewal)
  echo "연습용 인증서를 실제 인증서로 교체합니다"
fi

if [ -n "$EMAIL" ]; then
  CONTACT=(--email "$EMAIL" --no-eff-email)
else
  CONTACT=(--register-unsafely-without-email)
fi

# 1. 도메인이 이 서버를 가리키는지 먼저 확인 (틀리면 Let's Encrypt 실패가 쌓여 잠시 막힌다)
SERVER_IP=$(curl -s --max-time 5 https://checkip.amazonaws.com || true)
DOMAIN_IP=$(getent ahostsv4 "$DOMAIN" | awk 'NR==1{print $1}' || true)
echo "서버 공인 IP: ${SERVER_IP:-확인 실패} / $DOMAIN → ${DOMAIN_IP:-조회 실패}"
if [ -n "$SERVER_IP" ] && [ "$SERVER_IP" != "$DOMAIN_IP" ]; then
  echo "::error::$DOMAIN 이 이 서버($SERVER_IP)를 가리키지 않습니다. DuckDNS의 IP를 먼저 고치세요"
  exit 1
fi

# 2. Nginx가 80 포트에서 인증 확인 파일(.well-known)에 응답할 수 있게 띄운다
docker compose up -d nginx

# 3. 발급. Let's Encrypt가 http://$DOMAIN/.well-known/acme-challenge/... 를 확인한다
docker compose run --rm --entrypoint certbot certbot certonly \
  --webroot -w /var/www/certbot \
  -d "$DOMAIN" \
  "${CONTACT[@]}" --agree-tos --non-interactive \
  "${MODE[@]}"

# 4. 인증서가 생겼으니 Nginx가 HTTPS 설정을 고르도록 재시작, 갱신 컨테이너 시작
docker compose restart nginx
docker compose up -d certbot

sleep 2
code=$(curl -s -o /dev/null -w '%{http_code}' --resolve "$DOMAIN:443:127.0.0.1" -k "https://$DOMAIN/" || true)
redirect=$(curl -s -o /dev/null -w '%{http_code}' http://localhost/ || true)
echo "https 응답: $code (200 기대) / http 응답: $redirect (301 기대)"
if [ "$code" != "200" ] || [ "$redirect" != "301" ]; then
  echo "::error::HTTPS 전환 확인 실패. docker compose logs nginx 를 확인하세요"
  exit 1
fi
echo "완료: https://$DOMAIN"
