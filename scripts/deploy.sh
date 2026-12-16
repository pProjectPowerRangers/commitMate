#!/usr/bin/env bash
# D-7: EC2에서 main의 지정 커밋으로 업데이트 배포하고, 헬스체크 통과까지 확인한다.
# - 이미지는 GitHub Actions가 빌드해 GHCR에 올린다. 이 스크립트는 그 커밋의 이미지를 받아서 교체한다 (서버에서 빌드하지 않음)
# - GitHub Actions(deploy.yml)가 SSH로 이 파일을 서버에 넘겨 실행한다: bash -s -- <커밋 SHA>
# - 서버에서 손으로 실행해도 같다:  bash scripts/deploy.sh <커밋 SHA>
# 실패하면 0이 아닌 코드로 끝나서 Actions에 빨간불이 뜬다.
# 더 새 커밋이 헬스체크까지 통과해 배포돼 있으면 "배포 건너뜀"을 출력하고 0으로 끝난다 (예전 커밋으로 되돌리지 않음).
set -euo pipefail

SHA_ARG="${1:?배포할 커밋 SHA가 필요합니다}"
APP_DIR="${APP_DIR:-$HOME/commitMate}"
HEALTH_URL="http://localhost:8080/actuator/health"
WEB_URL="http://localhost/"   # D-8 Nginx. 인증서 전이면 화면(200), 후면 https로 이동(301)
API_PATH="/api/projects"      # 로그인 없이 열리는 공개 API. Nginx → app 프록시까지 확인한다
HEALTH_TRIES="${HEALTH_TRIES:-36}"   # 5초 간격 → 최대 3분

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

# #68 이후 JWT_SECRET이 없으면 앱이 재시작만 반복하므로, 빌드 전에 막는다
if ! grep -q '^JWT_SECRET=.' .env; then
  echo "::error::서버 .env에 JWT_SECRET이 없습니다 (docs/deploy.md의 .env 만들기 참고)"
  exit 1
fi

# D-8 이후 Nginx가 이 값으로 https 주소·CORS 허용 주소를 정한다
DOMAIN=$(env_value DOMAIN)
if [ -z "$DOMAIN" ]; then
  echo "::error::서버 .env에 DOMAIN이 없습니다 (docs/deploy-https.md 참고)"
  exit 1
fi

# 서버에서 직접 고친 파일이 있으면 멈춘다. git merge는 충돌하지 않는 수정을 그대로 남기므로
# 검사하지 않으면 CI를 거치지 않은 코드가 이미지에 들어간다 (.env처럼 무시 목록에 있는 파일은 제외)
if [ -n "$(git status --porcelain)" ]; then
  echo "::error::서버 작업 트리에 커밋되지 않은 변경이 있습니다. 서버에서 확인 후 정리하세요"
  git status --short
  exit 1
fi

git fetch --quiet origin main
if ! SHA=$(git rev-parse --verify --quiet "${SHA_ARG}^{commit}"); then
  echo "::error::$SHA_ARG 커밋을 찾을 수 없습니다"
  exit 1
fi
if ! git merge-base --is-ancestor "$SHA" origin/main; then
  echo "::error::$SHA 는 main에 없는 커밋입니다"
  exit 1
fi

# 앱 설정은 배포할 커밋의 compose 파일을 따른다. .env에 값이 있어도 compose가 넘기지 않으면 앱에 닿지 않는다
if ! grep -q 'JWT_SECRET:' <<< "$(git show "$SHA:docker-compose.yml")"; then
  echo "::error::$SHA 의 docker-compose.yml이 JWT_SECRET을 앱에 넘기지 않습니다 (#74 병합 필요)"
  exit 1
fi

git switch --quiet main
HEAD_SHA=$(git rev-parse HEAD)
# 헬스체크까지 통과한 커밋 기록. HEAD는 빌드·헬스체크가 실패해도 앞으로 가 있으므로 성공 여부를 알려주지 않는다
# (.git 안에 두어 작업 트리 검사에 걸리지 않게 함)
DEPLOYED_FILE="$(git rev-parse --absolute-git-dir)/commitmate-deployed-sha"
DEPLOYED_SHA=$(cat "$DEPLOYED_FILE" 2>/dev/null || true)

# CI가 늦게 끝난 예전 커밋의 배포가 뒤늦게 오면, 더 새 커밋이 헬스체크까지 통과한 경우에만 건너뛴다
if [ "$HEAD_SHA" != "$SHA" ] && git merge-base --is-ancestor "$SHA" "$HEAD_SHA"; then
  if [ "$DEPLOYED_SHA" = "$HEAD_SHA" ]; then
    echo "::notice::배포 건너뜀: 요청 ${SHA:0:7} 보다 새 커밋 ${HEAD_SHA:0:7} 이 이미 배포돼 있습니다"
    echo "배포 건너뜀"
    exit 0
  fi
  LAST_OK="${DEPLOYED_SHA:0:7}"
  echo "::error::서버는 더 새 커밋 ${HEAD_SHA:0:7} 에 있지만 배포 성공 기록이 없습니다 (마지막 성공: ${LAST_OK:-기록 없음})"
  echo "::error::예전 커밋으로 되돌리지 않습니다. Actions에서 Deploy를 main으로 다시 실행해 최신 커밋을 배포하세요"
  exit 1
fi

git merge --quiet --ff-only "$SHA"
if [ "$(git rev-parse HEAD)" != "$SHA" ]; then
  echo "::error::서버 커밋이 요청한 $SHA 와 다릅니다: $(git rev-parse HEAD)"
  exit 1
fi
echo "배포 커밋: $(git log --oneline -1)"

# 이미지는 Actions(deploy.yml의 build job)가 커밋 SHA 태그로 GHCR에 올려 둔다. 서버는 받아서 교체만 한다
# (예전에는 서버가 Gradle·npm 빌드를 직접 해서 2GB 서버에서 배포가 느리고 메모리가 모자랐다)
export IMAGE_TAG="$SHA"
mapfile -t APP_IMAGES < <(docker compose config --images | grep -F ":$IMAGE_TAG")
if [ "${#APP_IMAGES[@]}" -eq 0 ]; then
  echo "::error::$SHA 의 docker-compose.yml에 IMAGE_TAG를 쓰는 이미지가 없습니다 (GHCR 배포 전환 PR 병합 필요)"
  exit 1
fi
echo "받을 이미지: ${APP_IMAGES[*]}"
# compose pull은 build 설정이 있는 서비스의 실패를 경고로만 넘길 수 있어서, 받은 뒤 로컬에 있는지 직접 확인한다
docker compose pull --quiet app nginx || true
for image in "${APP_IMAGES[@]}"; do
  if ! docker image inspect "$image" > /dev/null 2>&1; then
    echo "::error::이미지를 받지 못했습니다: $image"
    echo "::error::Deploy의 build job이 성공했는지, 서버가 GHCR에 로그인돼 있는지 확인하세요 (docs/deploy.md 2-3)"
    exit 1
  fi
done

# --no-build: 이미지가 없으면 서버에서 빌드하지 않고 실패한다 (서버 빌드로 되돌아가 느려지는 일을 막음)
docker compose up -d --no-build

for i in $(seq 1 "$HEALTH_TRIES"); do
  code=$(curl -s -o /dev/null -w '%{http_code}' "$HEALTH_URL" || true)
  web=$(curl -s -o /dev/null -w '%{http_code}' "$WEB_URL" || true)
  case "$web" in
    # 인증서 발급 후(http → https 이동): 사용자 경로처럼 도메인으로 HTTPS 요청을 보내 인증서까지 검증한다
    # (--resolve로 DNS 대신 이 서버에 붙음. 만료되거나 신뢰할 수 없는 인증서면 000)
    301) mode="HTTPS"
         site_url="https://$DOMAIN$API_PATH"
         site=$(curl -s -o /dev/null -w '%{http_code}' --resolve "$DOMAIN:443:127.0.0.1" "$site_url" || true) ;;
    # 첫 인증서 발급 전: HTTP 전용 설정에서 프록시만 확인
    200) mode="HTTP 전용(인증서 발급 전)"
         site_url="http://localhost$API_PATH"
         site=$(curl -s -o /dev/null -w '%{http_code}' "$site_url" || true) ;;
    *)   mode="응답 없음"; site_url="$WEB_URL"; site="$web" ;;
  esac
  if [ "$code" = "200" ] && [ "$site" = "200" ]; then
    echo "헬스체크 통과 (${i}번째 확인, Nginx $mode, $site_url → $site)"
    echo "$SHA" > "$DEPLOYED_FILE"
    # 이미지 정리 (디스크 20GB). 지금 배포한 것과 직전에 성공한 것만 남긴다 (직전 것은 빠른 롤백용, docs/deploy.md 3장)
    # :deployed 태그는 IMAGE_TAG 없이 docker compose 명령을 써도 지금 배포한 이미지로 뜨게 한다
    # 정리 실패로 성공한 배포가 실패로 보이지 않게 한다
    for image in "${APP_IMAGES[@]}"; do
      repo="${image%:*}"
      docker tag "$image" "$repo:deployed" || true
      docker image ls "$repo" --format '{{.Tag}}' | while read -r tag; do
        case "$tag" in
          "$SHA"|deployed|"$DEPLOYED_SHA") ;;
          *) docker image rm "$repo:$tag" > /dev/null 2>&1 || true ;;
        esac
      done
    done
    docker image prune -f > /dev/null || true
    exit 0
  fi
  sleep 5
done

echo "::error::헬스체크 실패: $((HEALTH_TRIES * 5))초 안에 앱(${HEALTH_URL} → ${code}, 200 기대)·Nginx $mode(${site_url} → ${site}, 200 기대)가 준비되지 않았습니다"
docker compose ps
# 스택 트레이스가 길어서 마지막 줄만 보면 원인이 안 보인다 → 원인 줄을 먼저 뽑는다
echo "--- app 로그에서 원인 줄"
# (재시작할 때마다 같은 줄이 반복되므로 중복 제거)
docker compose logs --no-log-prefix app 2>&1 | grep "Caused by:" | awk '!seen[$0]++' | tail -5 || true
echo "--- app 로그 마지막 30줄"
docker compose logs --tail 30 app
echo "--- nginx 로그 마지막 20줄"
docker compose logs --tail 20 nginx
exit 1
