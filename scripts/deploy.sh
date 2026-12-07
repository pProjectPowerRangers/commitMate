#!/usr/bin/env bash
# D-7: EC2에서 main의 지정 커밋으로 업데이트 배포하고, 헬스체크 통과까지 확인한다.
# - GitHub Actions(deploy.yml)가 SSH로 이 파일을 서버에 넘겨 실행한다: bash -s -- <커밋 SHA>
# - 서버에서 손으로 실행해도 같다:  bash scripts/deploy.sh <커밋 SHA>
# 실패하면 0이 아닌 코드로 끝나서 Actions에 빨간불이 뜬다.
set -euo pipefail

SHA="${1:?배포할 커밋 SHA가 필요합니다}"
APP_DIR="${APP_DIR:-$HOME/commitMate}"
HEALTH_URL="http://localhost:8080/actuator/health"
HEALTH_TRIES="${HEALTH_TRIES:-36}"   # 5초 간격 → 최대 3분

cd "$APP_DIR"

# #68 이후 JWT_SECRET이 없으면 앱이 재시작만 반복하므로, 빌드 전에 막는다
if ! grep -q '^JWT_SECRET=.' .env; then
  echo "::error::서버 .env에 JWT_SECRET이 없습니다 (docs/deploy.md의 .env 만들기 참고)"
  exit 1
fi

git fetch --quiet origin main
if ! git merge-base --is-ancestor "$SHA" origin/main; then
  echo "::error::$SHA 는 main에 없는 커밋입니다"
  exit 1
fi
# 서버에서 파일을 직접 고쳐 두었으면 여기서 멈춘다 (덮어쓰지 않음)
git switch --quiet main
git merge --quiet --ff-only "$SHA"
echo "배포 커밋: $(git log --oneline -1)"

docker compose up -d --build

for i in $(seq 1 "$HEALTH_TRIES"); do
  code=$(curl -s -o /dev/null -w '%{http_code}' "$HEALTH_URL" || true)
  if [ "$code" = "200" ]; then
    echo "헬스체크 통과 (${i}번째 확인)"
    docker image prune -f > /dev/null   # 빌드마다 쌓이는 이전 이미지 정리 (디스크 20GB)
    exit 0
  fi
  sleep 5
done

echo "::error::헬스체크 실패: $((HEALTH_TRIES * 5))초 안에 ${HEALTH_URL} 이 200을 주지 않았습니다"
docker compose ps
# 스택 트레이스가 길어서 마지막 줄만 보면 원인이 안 보인다 → 원인 줄을 먼저 뽑는다
echo "--- app 로그에서 원인 줄"
# (재시작할 때마다 같은 줄이 반복되므로 중복 제거)
docker compose logs --no-log-prefix app 2>&1 | grep "Caused by:" | awk '!seen[$0]++' | tail -5 || true
echo "--- app 로그 마지막 30줄"
docker compose logs --tail 30 app
exit 1
