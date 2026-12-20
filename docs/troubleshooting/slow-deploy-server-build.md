# 배포가 느리다: 2GB 서버가 배포마다 이미지를 직접 빌드함

> 작성 D(우주) · 2026-12-16 · 파일: `.github/workflows/deploy.yml`, `scripts/deploy.sh`, `docker-compose.yml` · 절차: [deploy.md](../deploy.md)

## 문제
main에 병합하고 서버에 반영될 때까지 오래 걸렸다. 배포 중에는 서버 전체가 느려졌다.

## 원인
- `deploy.sh`가 서버에서 `docker compose up -d --build`를 실행했다. **t3.small(메모리 2GB)** 이 배포마다 Gradle `bootJar`와 `npm ci` + Vite 빌드를 직접 했다
- 같은 서버에서 MySQL과 기존 앱이 계속 돌고 있어서 빌드가 메모리를 다퉜고, 모자라면 스왑(디스크)을 썼다
- CI도 같은 코드를 이미 빌드했지만 검증용이라 결과물을 버렸다. **같은 빌드를 두 번 했고, 무거운 쪽을 가장 작은 기계가 맡았다**

## 대안
| 대안 | 판단 |
|---|---|
| 인스턴스를 키운다 (t3.medium 이상) | 빌드는 빨라지지만 비용이 늘고, 서버가 빌드하는 구조와 이중 빌드는 그대로 |
| 서버의 Docker 빌드 캐시를 더 잘 살린다 | 의존성이 바뀌지 않으면 빨라지지만, 소스 컴파일과 메모리 경쟁은 남는다 |
| CI 러너가 이미지를 빌드해 레지스트리(GHCR·ECR·Docker Hub)에 올리고 서버는 받기만 | 서버는 다운로드 + 컨테이너 교체만 한다. 커밋 SHA 태그로 어떤 코드가 떠 있는지 정확하고, 롤백은 이전 태그로 바꾸기만 하면 된다 |

레지스트리는 **GHCR**로 했다. 저장소가 GitHub에 있어서 Actions의 `GITHUB_TOKEN`만으로 올리고 받을 수 있다. 별도 계정·IAM 설정이 필요 없고, 서버에 오래 쓰는 토큰을 두지 않아도 된다. ECR은 IAM 역할·자격 증명이 더 필요하고, Docker Hub는 별도 계정과 받기 횟수 제한이 있다.

## 선택 이유와 구현
- build job: app·nginx 이미지를 `ghcr.io/pprojectpowerrangers/commitmate-{app,nginx}:<커밋 SHA>`로 push. GitHub Actions 캐시(`type=gha`)로 의존성 레이어를 재사용한다
- deploy job: deploy job의 일회용 `GITHUB_TOKEN`으로 서버에서 `docker login` → `deploy.sh` → `docker logout`
- `deploy.sh`: 대상 커밋의 app·nginx 이미지를 `docker pull`로 하나씩 먼저 확보 → 커밋 fast-forward → `IMAGE_TAG=<SHA>`로 `docker compose up -d --no-build`. `--no-build`라서 이미지가 없으면 조용히 서버 빌드로 돌아가지 않고 실패한다
- 이미지는 지금 것과 직전 성공한 것만 남긴다 (디스크 20GB, 빠른 롤백용). `:deployed` 태그는 `IMAGE_TAG` 없이 compose 명령을 써도 지금 배포된 이미지로 뜨게 한다
- 기존 검사(작업 트리 변경, 예전 커밋 배포 막기, 헬스체크)는 그대로 둔다
- 이미지는 `docker pull`로 하나씩 받고 실패하면 멈춘다. fast-forward 전에 받아서, 못 받으면 서버 커밋도 그대로 둔다
- 롤백은 `deploy.sh --rollback <SHA>`: 남아 있는 이미지로 바꾸고 헬스체크를 통과하면 배포 성공 기록·`:deployed` 태그도 갱신한다 (헬스체크 실패 시 자동 롤백은 하지 않는다. 롤백이 해결하지 못하는 경우와 손으로 정리하는 방법은 [deploy.md 3-1](../deploy.md#3-1-롤백이-해결하지-못하는-경우))
- 토스 클라이언트 키(`VITE_TOSS_CLIENT_KEY`)는 빌드 시점 값이라 서버 `.env`에서 GitHub 저장소 변수 `TOSS_CLIENT_KEY`로 옮겼다

## 전후 결과
수치는 실제로 잰 것만 적는다. Actions 실행 요약의 "걸린 시간"(SSH 접속 ~ 헬스체크 통과)과 build job 실행 시간을 [deploy.md 9번](../deploy.md#9-실제-배포-기록) 표에 옮긴 뒤 여기에 요약한다.

| 항목 | 전환 전 (서버 빌드) | 전환 후 (GHCR) |
|---|---|---|
| deploy job 걸린 시간 | (측정 필요) | (측정 필요) |
| build job 시간 | 없음 (서버가 빌드) | (측정 필요) |
| 배포 중 서버 메모리·스왑 | (측정 필요) | (측정 필요) |
